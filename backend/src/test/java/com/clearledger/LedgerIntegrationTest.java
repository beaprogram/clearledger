package com.clearledger;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LedgerIntegrationTest {
  @Autowired Ledger ledger;
  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;

  @BeforeEach
  void clear() {
    for (String table :
        List.of(
            "match_results",
            "allocations",
            "audit_events",
            "proposals",
            "reconciliation_runs",
            "import_batches",
            "payments",
            "invoices")) jdbc.update("DELETE FROM " + table);
  }

  void invoices(String rows) {
    ledger.importCsv(
        "alex",
        "invoices",
        "invoices.csv",
        ("reference,customer,currency,amount\n" + rows).getBytes(StandardCharsets.UTF_8));
  }

  void payments(String rows) {
    ledger.importCsv(
        "alex",
        "payments",
        "payments.csv",
        ("reference,invoice_reference,currency,amount\n" + rows).getBytes(StandardCharsets.UTF_8));
  }

  void seed() {
    invoices("I1,Customer,CAD,60.00\nI2,Customer,CAD,40.00\nI3,Customer,USD,100.00\n");
    payments("P1,UNKNOWN,CAD,100.00\n");
  }

  String inv(String ref) {
    return ledger.workspace().invoices().stream()
        .filter(i -> i.reference().equals(ref))
        .findFirst()
        .orElseThrow()
        .id();
  }

  String pay() {
    return ledger.workspace().payments().getFirst().id();
  }

  String propose(String actor, String invoice, String amount) {
    return ledger.propose(
        actor,
        new Ledger.Propose(
            pay(),
            "Verified remittance",
            List.of(new Ledger.Line(inv(invoice), new BigDecimal(amount)))));
  }

  @Test
  void duplicate_upload_is_idempotent() {
    seed();
    var result =
        ledger.importCsv(
            "alex",
            "payments",
            "copy.csv",
            "reference,invoice_reference,currency,amount\nP1,UNKNOWN,CAD,100.00\n".getBytes());
    assertThat(result.get("duplicate")).isEqualTo(true);
    assertThat(ledger.workspace().payments()).hasSize(1);
    assertThat(ledger.workspace().batches()).hasSize(2);
  }

  @Test
  void invalid_later_row_rolls_back_earlier_row_and_audit() {
    assertThatThrownBy(() -> invoices("I1,Customer,CAD,60.00\nI2,Customer,CAD,-1.00\n"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(ledger.workspace().invoices()).isEmpty();
    assertThat(ledger.workspace().batches()).isEmpty();
    assertThat(ledger.workspace().audit()).isEmpty();
  }

  @Test
  void changed_file_cannot_overwrite_existing_reference() {
    seed();
    assertThatThrownBy(() -> payments("P1,UNKNOWN,CAD,999.00\n"))
        .isInstanceOf(Ledger.Conflict.class);
    assertThat(ledger.workspace().payments().getFirst().amount()).isEqualByComparingTo("100.00");
  }

  @Test
  void split_approval_updates_both_invoices_and_payment_once() {
    seed();
    var id =
        ledger.propose(
            "alex",
            new Ledger.Propose(
                pay(),
                "Covers both invoices",
                List.of(
                    new Ledger.Line(inv("I1"), new BigDecimal("60")),
                    new Ledger.Line(inv("I2"), new BigDecimal("40")))));
    assertThat(ledger.workspace().payments().getFirst().remaining()).isEqualByComparingTo("100");
    ledger.review("morgan", id, new Ledger.Review(0, "Checked remittance"), true);
    assertThat(ledger.workspace().payments().getFirst().remaining()).isZero();
    assertThat(ledger.workspace().invoices().stream().filter(i -> i.currency().equals("CAD")))
        .allMatch(i -> i.remaining().signum() == 0);
    assertThatThrownBy(() -> ledger.review("jordan", id, new Ledger.Review(0, "Again"), true))
        .isInstanceOf(Ledger.Conflict.class);
    assertThat(
            ledger.workspace().audit().stream().filter(a -> a.action().equals("APPROVED")).count())
        .isEqualTo(1);
  }

  @Test
  void self_review_and_currency_mismatch_rejected() {
    seed();
    var id = propose("morgan", "I1", "60");
    assertThatThrownBy(() -> ledger.review("morgan", id, new Ledger.Review(0, "My own"), true))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> propose("alex", "I3", "10"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(ledger.workspace().payments().getFirst().remaining()).isEqualByComparingTo("100");
  }

  @Test
  void reject_does_not_move_balances() {
    seed();
    var id = propose("alex", "I1", "60");
    ledger.review("morgan", id, new Ledger.Review(0, "Evidence missing"), false);
    assertThat(ledger.workspace().payments().getFirst().remaining()).isEqualByComparingTo("100");
    assertThat(ledger.workspace().proposals().getFirst().status()).isEqualTo("REJECTED");
  }

  @Test
  void competing_approvals_cannot_overallocate_and_roll_back_together() throws Exception {
    seed();
    String a = propose("alex", "I1", "60"), b = propose("alex", "I1", "60");
    var start = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(2)) {
      var futures =
          List.of(a, b).stream()
              .map(
                  id ->
                      executor.submit(
                          () -> {
                            start.await();
                            try {
                              ledger.review("morgan", id, new Ledger.Review(0, "Checked"), true);
                              return true;
                            } catch (Ledger.Conflict e) {
                              return false;
                            }
                          }))
              .toList();
      start.countDown();
      int successes = 0;
      for (var f : futures) if (f.get(20, TimeUnit.SECONDS)) successes++;
      assertThat(successes).isEqualTo(1);
    }
    assertThat(ledger.workspace().payments().getFirst().remaining()).isEqualByComparingTo("40");
    assertThat(
            ledger.workspace().audit().stream()
                .filter(audit -> audit.action().equals("APPROVED"))
                .count())
        .isEqualTo(1);
  }

  @Test
  void payment_insufficient_at_approval_rolls_back_invoice_changes() {
    invoices("I1,A,CAD,60\nI2,B,CAD,60\n");
    payments("P1,UNKNOWN,CAD,100\n");
    String a = propose("alex", "I1", "60"), b = propose("alex", "I2", "60");
    ledger.review("morgan", a, new Ledger.Review(0, "Checked"), true);
    assertThatThrownBy(() -> ledger.review("morgan", b, new Ledger.Review(0, "Checked"), true))
        .isInstanceOf(Ledger.Conflict.class);
    assertThat(
            ledger.workspace().invoices().stream()
                .filter(i -> i.reference().equals("I2"))
                .findFirst()
                .orElseThrow()
                .remaining())
        .isEqualByComparingTo("60");
    assertThat(
            ledger.workspace().proposals().stream()
                .filter(p -> p.id().equals(b))
                .findFirst()
                .orElseThrow()
                .status())
        .isEqualTo("PENDING");
  }

  @Test
  void replay_uses_original_snapshot_after_live_balances_change() {
    seed();
    String run = ledger.requestRun("alex", new Ledger.RunRequest("v1", null, false));
    ledger.process(Objects.requireNonNull(ledger.claim()));
    String p = propose("alex", "I1", "60");
    ledger.review("morgan", p, new Ledger.Review(0, "Checked"), true);
    String replay = ledger.requestRun("alex", new Ledger.RunRequest("v2", run, false));
    ledger.process(Objects.requireNonNull(ledger.claim()));
    var r =
        ledger.workspace().runs().stream()
            .filter(x -> x.id().equals(replay))
            .findFirst()
            .orElseThrow();
    assertThat(r.results().getFirst().outcome()).isEqualTo("UNMATCHED");
    assertThat(r.replayOf()).isEqualTo(run);
  }

  @Test
  void expired_claim_recovers_without_duplicate_results() {
    seed();
    String run = ledger.requestRun("alex", new Ledger.RunRequest("v1", null, true));
    assertThat(ledger.claim()).isNull();
    assertThat(ledger.workspace().runs().getFirst().status()).isEqualTo("RUNNING");
    jdbc.update(
        "UPDATE reconciliation_runs SET lease_until=? WHERE id=?",
        java.sql.Timestamp.from(Instant.now().minusSeconds(30)),
        run);
    assertThat(ledger.claim()).isEqualTo(run);
    ledger.process(run);
    ledger.process(run);
    var r = ledger.workspace().runs().getFirst();
    assertThat(r.attempts()).isEqualTo(2);
    assertThat(r.results()).hasSize(1);
    assertThat(r.status()).isEqualTo("COMPLETED");
  }

  @Test
  void malformed_proposals_and_missing_rule_return_validation_errors() throws Exception {
    mvc.perform(
            post("/api/proposals")
                .with(user("alex").roles("ANALYST"))
                .with(csrf())
                .contentType("application/json")
                .content("{\"paymentId\":\"x\",\"reason\":\"test\",\"lines\":[null]}"))
        .andExpect(status().isUnprocessableEntity());
    mvc.perform(
            post("/api/runs")
                .with(user("alex").roles("ANALYST"))
                .with(csrf())
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isUnprocessableEntity());
  }

  @Test
  void real_session_login_and_logout_require_csrf() throws Exception {
    mvc.perform(post("/api/login").param("username", "alex").param("password", "ClearDemo!2026"))
        .andExpect(status().isForbidden());
    var result =
        mvc.perform(
                post("/api/login")
                    .with(csrf())
                    .param("username", "alex")
                    .param("password", "ClearDemo!2026"))
            .andExpect(status().isNoContent())
            .andReturn();
    var session =
        (org.springframework.mock.web.MockHttpSession) result.getRequest().getSession(false);
    mvc.perform(get("/api/me").session(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("alex"));
    mvc.perform(post("/api/logout").session(session)).andExpect(status().isForbidden());
    mvc.perform(post("/api/logout").session(session).with(csrf()))
        .andExpect(status().isNoContent());
  }

  @Test
  void auth_csrf_and_roles_enforced_at_api() throws Exception {
    mvc.perform(get("/api/workspace")).andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/runs")
                .with(user("alex").roles("ANALYST"))
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/proposals/x/approve")
                .with(user("alex").roles("ANALYST"))
                .with(csrf())
                .contentType("application/json")
                .content("{\"version\":0,\"note\":\"Check\"}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/runs")
                .with(user("casey").roles("AUDITOR"))
                .with(csrf())
                .contentType("application/json")
                .content("{\"ruleVersion\":\"v1\",\"pauseOnce\":false}"))
        .andExpect(status().isForbidden());
  }
}
