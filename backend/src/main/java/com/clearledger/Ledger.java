package com.clearledger;

import com.clearledger.Entities.*;
import com.clearledger.Matching.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class Ledger {
  @PersistenceContext EntityManager em;
  final ObjectMapper json;

  Ledger(ObjectMapper json) {
    this.json = json;
  }

  public static class Conflict extends RuntimeException {
    Conflict(String s) {
      super(s);
    }
  }

  record Line(
      @NotBlank String invoiceId,
      @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount) {}

  record Propose(
      @NotBlank String paymentId,
      @NotBlank @Size(max = 1000) String reason,
      @NotNull @Size(min = 1, max = 20) List<@NotNull @Valid Line> lines) {}

  record Review(@Min(0) long version, @NotBlank @Size(max = 1000) String note) {}

  record RunRequest(
      @NotBlank String ruleVersion, @Size(max = 36) String replayOf, boolean pauseOnce) {}

  record InvoiceView(
      String id,
      String reference,
      String customer,
      String currency,
      BigDecimal amount,
      BigDecimal remaining) {}

  record PaymentView(
      String id,
      String reference,
      String invoiceReference,
      String currency,
      BigDecimal amount,
      BigDecimal remaining) {}

  record AllocationView(String invoiceId, String reference, BigDecimal amount) {}

  record ProposalView(
      String id,
      String paymentId,
      String paymentReference,
      String proposedBy,
      String reviewedBy,
      String status,
      String reason,
      String reviewNote,
      long version,
      Instant createdAt,
      List<AllocationView> lines) {}

  record BatchView(
      String id,
      String kind,
      String filename,
      int rowCount,
      String importedBy,
      Instant createdAt) {}

  record AuditView(
      String id, String actor, String action, String subject, String detail, Instant createdAt) {}

  record ResultView(
      String paymentId, String outcome, String explanation, List<String> candidates) {}

  record RunView(
      String id,
      String ruleVersion,
      String status,
      int attempts,
      boolean pauseOnce,
      String replayOf,
      String failure,
      Instant createdAt,
      List<ResultView> results) {}

  record Workspace(
      List<InvoiceView> invoices,
      List<PaymentView> payments,
      List<ProposalView> proposals,
      List<BatchView> batches,
      List<RunView> runs,
      List<AuditView> audit) {}

  <T> List<T> all(Class<T> type, String entity) {
    return em.createQuery("select e from " + entity + " e", type).getResultList();
  }

  <T> T required(Class<T> type, String id) {
    T item = em.find(type, id);
    if (item == null) throw new NoSuchElementException("Record not found");
    return item;
  }

  <T> T lock(Class<T> type, String id) {
    T item = em.find(type, id, LockModeType.PESSIMISTIC_WRITE);
    if (item == null) throw new NoSuchElementException("Record not found");
    return item;
  }

  void audit(String actor, String action, String subject, String detail) {
    var a = new Audit();
    a.actor = actor;
    a.action = action;
    a.subject = subject;
    a.detail = detail;
    em.persist(a);
  }

  String encode(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (Exception e) {
      throw new IllegalStateException("Cannot encode snapshot", e);
    }
  }

  <T> T decode(String value, Class<T> type) {
    try {
      return json.readValue(value, type);
    } catch (Exception e) {
      throw new IllegalStateException("Cannot read stored snapshot", e);
    }
  }

  @Transactional(readOnly = true)
  public Workspace workspace() {
    var invoices = all(Invoice.class, "Invoice");
    var payments = all(Payment.class, "Payment");
    var invoiceMap = invoices.stream().collect(Collectors.toMap(i -> i.id, i -> i));
    var paymentMap = payments.stream().collect(Collectors.toMap(p -> p.id, p -> p));
    var allocations = all(Allocation.class, "Allocation");
    var results = all(MatchResult.class, "MatchResult");
    return new Workspace(
        invoices.stream()
            .sorted(Comparator.comparing(i -> i.reference))
            .map(
                i ->
                    new InvoiceView(
                        i.id, i.reference, i.customer, i.currency, i.amount, i.remaining()))
            .toList(),
        payments.stream()
            .sorted(Comparator.comparing(p -> p.reference))
            .map(
                p ->
                    new PaymentView(
                        p.id, p.reference, p.invoiceReference, p.currency, p.amount, p.remaining()))
            .toList(),
        all(Proposal.class, "Proposal").stream()
            .sorted(Comparator.comparing((Proposal p) -> p.createdAt).reversed())
            .map(
                p ->
                    new ProposalView(
                        p.id,
                        p.paymentId,
                        paymentMap.get(p.paymentId).reference,
                        p.proposedBy,
                        p.reviewedBy,
                        p.status,
                        p.reason,
                        p.reviewNote,
                        p.version,
                        p.createdAt,
                        allocations.stream()
                            .filter(a -> a.proposalId.equals(p.id))
                            .map(
                                a ->
                                    new AllocationView(
                                        a.invoiceId,
                                        invoiceMap.get(a.invoiceId).reference,
                                        a.amount))
                            .toList()))
            .toList(),
        all(Batch.class, "Batch").stream()
            .sorted(Comparator.comparing((Batch b) -> b.createdAt).reversed())
            .map(
                b -> new BatchView(b.id, b.kind, b.filename, b.rowCount, b.importedBy, b.createdAt))
            .toList(),
        all(Run.class, "Run").stream()
            .sorted(Comparator.comparing((Run r) -> r.createdAt).reversed())
            .map(
                r ->
                    new RunView(
                        r.id,
                        r.ruleVersion,
                        r.status,
                        r.attempts,
                        r.pauseOnce,
                        r.replayOf,
                        r.failure,
                        r.createdAt,
                        results.stream()
                            .filter(m -> m.runId.equals(r.id))
                            .map(
                                m ->
                                    new ResultView(
                                        m.paymentId,
                                        m.outcome,
                                        m.explanation,
                                        Arrays.asList(decode(m.candidates, String[].class))))
                            .toList()))
            .toList(),
        all(Audit.class, "Audit").stream()
            .sorted(Comparator.comparing((Audit a) -> a.createdAt).reversed())
            .map(a -> new AuditView(a.id, a.actor, a.action, a.subject, a.detail, a.createdAt))
            .toList());
  }

  static BigDecimal money(String raw) {
    try {
      var m = new BigDecimal(raw);
      if (m.scale() > 2 || m.signum() <= 0 || m.precision() - m.scale() > 12)
        throw new NumberFormatException();
      return m.setScale(2);
    } catch (Exception e) {
      throw new IllegalArgumentException(
          "Amounts must be positive, use at most 2 decimals and fit within 12 integer digits");
    }
  }

  static String field(String s, int max, String label) {
    if (s == null || s.isBlank() || s.length() > max || s.chars().anyMatch(c -> c < 32))
      throw new IllegalArgumentException("Invalid " + label);
    return s.trim();
  }

  static String currency(String s) {
    if (!Set.of("CAD", "USD", "EUR").contains(s))
      throw new IllegalArgumentException("Currency must be CAD, USD or EUR");
    return s;
  }

  public Map<String, Object> importCsv(String actor, String kind, String filename, byte[] bytes) {
    if (!Set.of("invoices", "payments").contains(kind))
      throw new IllegalArgumentException("Import kind must be invoices or payments");
    if (bytes.length > 1048576) throw new IllegalArgumentException("File is larger than 1 MiB");
    String digest;
    try {
      digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    var existing =
        em.createQuery("select b from Batch b where b.kind=:k and b.digest=:d", Batch.class)
            .setParameter("k", kind)
            .setParameter("d", digest)
            .getResultList();
    if (!existing.isEmpty())
      return Map.of(
          "duplicate",
          true,
          "batchId",
          existing.getFirst().id,
          "rows",
          existing.getFirst().rowCount);
    var rows = Csv.parse(bytes);
    var expected =
        kind.equals("invoices")
            ? List.of("reference", "customer", "currency", "amount")
            : List.of("reference", "invoice_reference", "currency", "amount");
    if (!rows.getFirst().equals(expected))
      throw new IllegalArgumentException("Expected CSV header: " + String.join(",", expected));
    Set<String> seen = new HashSet<>();
    for (int n = 1; n < rows.size(); n++) {
      var row = rows.get(n);
      String ref = field(row.get(0), 80, "reference on row " + (n + 1));
      if (!seen.add(ref)) throw new IllegalArgumentException("Duplicate reference in file: " + ref);
      long count =
          em.createQuery(
                  "select count(e) from "
                      + (kind.equals("invoices") ? "Invoice" : "Payment")
                      + " e where e.reference=:r",
                  Long.class)
              .setParameter("r", ref)
              .getSingleResult();
      if (count > 0)
        throw new Conflict(
            "Reference already imported: " + ref + ". Original records are never overwritten.");
      var amount = money(row.get(3));
      String cur = currency(row.get(2));
      if (kind.equals("invoices")) {
        var i = new Invoice();
        i.reference = ref;
        i.customer = field(row.get(1), 120, "customer");
        i.currency = cur;
        i.amount = amount;
        em.persist(i);
      } else {
        var p = new Payment();
        p.reference = ref;
        p.invoiceReference = field(row.get(1), 80, "invoice reference (use UNKNOWN if absent)");
        p.currency = cur;
        p.amount = amount;
        em.persist(p);
      }
    }
    var batch = new Batch();
    batch.kind = kind;
    batch.digest = digest;
    batch.filename = field(filename, 160, "file name");
    batch.rowCount = rows.size() - 1;
    batch.importedBy = actor;
    em.persist(batch);
    audit(actor, "IMPORTED", batch.id, kind + ": " + batch.rowCount + " rows; SHA-256 " + digest);
    return Map.of("duplicate", false, "batchId", batch.id, "rows", batch.rowCount);
  }

  public String propose(String actor, Propose input) {
    var payment = lock(Payment.class, input.paymentId());
    String reason = field(input.reason(), 1000, "proposal reason");
    if (input.lines() == null || input.lines().isEmpty() || input.lines().size() > 20)
      throw new IllegalArgumentException("Choose 1–20 invoice allocations");
    var ids = new HashSet<String>();
    BigDecimal total = BigDecimal.ZERO;
    for (var line : input.lines()) {
      if (!ids.add(line.invoiceId()))
        throw new IllegalArgumentException("An invoice may appear only once");
      var inv = required(Invoice.class, line.invoiceId());
      var amount = money(line.amount() == null ? "" : line.amount().toPlainString());
      if (!inv.currency.equals(payment.currency))
        throw new IllegalArgumentException("Payment and invoice currencies must agree");
      if (amount.compareTo(inv.remaining()) > 0)
        throw new Conflict("Allocation exceeds outstanding invoice balance");
      total = total.add(amount);
    }
    if (total.compareTo(payment.remaining()) > 0)
      throw new Conflict("Allocation exceeds unallocated payment balance");
    var p = new Proposal();
    p.paymentId = payment.id;
    p.proposedBy = actor;
    p.reason = reason;
    em.persist(p);
    for (var line : input.lines()) {
      var a = new Allocation();
      a.proposalId = p.id;
      a.invoiceId = line.invoiceId();
      a.amount = line.amount().setScale(2);
      em.persist(a);
    }
    audit(
        actor,
        "PROPOSED",
        p.id,
        "Payment "
            + payment.reference
            + "; allocation "
            + total.toPlainString()
            + " "
            + payment.currency
            + "; "
            + reason);
    return p.id;
  }

  public void review(String actor, String id, Review input, boolean approve) {
    var p = lock(Proposal.class, id);
    if (p.version != input.version())
      throw new Conflict("Proposal changed. Reload before reviewing.");
    if (!p.status.equals("PENDING")) throw new Conflict("Proposal has already been reviewed");
    if (p.proposedBy.equals(actor))
      throw new IllegalArgumentException(
          "Independent review required: you cannot review your own proposal");
    String note = field(input.note(), 1000, "review note");
    if (approve) {
      var payment = lock(Payment.class, p.paymentId);
      var lines =
          em.createQuery(
                  "select a from Allocation a where a.proposalId=:p order by a.invoiceId",
                  Allocation.class)
              .setParameter("p", id)
              .getResultList();
      BigDecimal total = BigDecimal.ZERO;
      for (var a : lines) {
        var inv = lock(Invoice.class, a.invoiceId);
        if (!payment.currency.equals(inv.currency))
          throw new IllegalArgumentException("Currency mismatch");
        if (a.amount.compareTo(inv.remaining()) > 0)
          throw new Conflict("Invoice balance changed; create a new proposal");
        inv.allocated = inv.allocated.add(a.amount);
        total = total.add(a.amount);
      }
      if (total.compareTo(payment.remaining()) > 0)
        throw new Conflict("Payment balance changed; create a new proposal");
      payment.allocated = payment.allocated.add(total);
    }
    p.status = approve ? "APPROVED" : "REJECTED";
    p.reviewedBy = actor;
    p.reviewNote = note;
    p.reviewedAt = Instant.now();
    audit(actor, p.status, p.id, note);
  }

  public String requestRun(String actor, RunRequest request) {
    if (!Set.of("v1", "v2").contains(request.ruleVersion()))
      throw new IllegalArgumentException("Rule must be v1 or v2");
    long active =
        em.createQuery(
                "select count(r) from Run r where r.status in ('PENDING','RUNNING')", Long.class)
            .getSingleResult();
    if (active >= 10) throw new Conflict("Wait for queued runs to finish");
    var r = new Run();
    r.ruleVersion = request.ruleVersion();
    r.requestedBy = actor;
    r.pauseOnce = request.pauseOnce();
    if (request.replayOf() != null && !request.replayOf().isBlank()) {
      var original = required(Run.class, request.replayOf());
      r.snapshot = original.snapshot;
      r.replayOf = original.id;
    } else {
      // One statement gives Oracle statement-level read consistency across both tables.
      // Separate SELECTs at READ COMMITTED could observe opposite sides of an approval.
      var invoices = new ArrayList<Row>();
      var payments = new ArrayList<Row>();
      @SuppressWarnings("unchecked")
      List<Object[]> source =
          em.createNativeQuery(
                  "SELECT 'I', id, reference, reference AS invoice_reference, currency,"
                      + " amount-allocated FROM invoices UNION ALL SELECT 'P', id, reference,"
                      + " invoice_reference, currency, amount-allocated FROM payments")
              .getResultList();
      for (var item : source) {
        var row =
            new Row(
                (String) item[1],
                (String) item[2],
                (String) item[3],
                (String) item[4],
                (BigDecimal) item[5]);
        if (item[0].toString().equals("I")) invoices.add(row);
        else payments.add(row);
      }
      if (payments.isEmpty()) throw new IllegalArgumentException("Import payments first");
      r.snapshot = encode(new Snapshot(invoices, payments));
    }
    em.persist(r);
    audit(
        actor,
        "RUN_QUEUED",
        r.id,
        "Rule "
            + r.ruleVersion
            + (r.replayOf == null ? "; new snapshot" : "; replay of " + r.replayOf));
    return r.id;
  }

  public String claim() {
    var now = Instant.now();
    var candidates =
        em.createQuery(
                "select r from Run r where r.status='PENDING' or (r.status='RUNNING' and"
                    + " r.leaseUntil<:now) order by r.createdAt",
                Run.class)
            .setParameter("now", now)
            .setMaxResults(1)
            .getResultList();
    if (candidates.isEmpty()) return null;
    var r = lock(Run.class, candidates.getFirst().id);
    if (!(r.status.equals("PENDING") || (r.status.equals("RUNNING") && r.leaseUntil.isBefore(now))))
      return null;
    r.status = "RUNNING";
    r.attempts++;
    r.leaseUntil = now.plusSeconds(10);
    audit("worker", "RUN_CLAIMED", r.id, "Attempt " + r.attempts);
    if (r.pauseOnce && r.attempts == 1) {
      audit(
          "worker",
          "INTERRUPTION_SIMULATED",
          r.id,
          "Demo pauses after durable claim. Lease expiry permits recovery; no results have"
              + " committed.");
      return null;
    }
    return r.id;
  }

  public void process(String id) {
    var r = lock(Run.class, id);
    if (!r.status.equals("RUNNING")) return;
    var decisions = Matching.match(decode(r.snapshot, Snapshot.class), r.ruleVersion);
    for (var d : decisions) {
      var m = new MatchResult();
      m.runId = id;
      m.paymentId = d.paymentId();
      m.outcome = d.outcome();
      m.explanation = d.explanation();
      m.candidates = encode(d.candidates());
      em.persist(m);
    }
    r.status = "COMPLETED";
    r.leaseUntil = null;
    audit(
        "worker",
        "RUN_COMPLETED",
        id,
        decisions.size() + " decisions; rule " + r.ruleVersion + "; attempts " + r.attempts);
  }

  public void fail(String id) {
    var r = lock(Run.class, id);
    if (!r.status.equals("COMPLETED")) {
      r.status = "FAILED";
      r.failure = "Processing failed. Original snapshot retained; request a replay.";
      audit("worker", "RUN_FAILED", id, r.failure);
    }
  }
}
