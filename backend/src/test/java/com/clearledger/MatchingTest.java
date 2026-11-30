package com.clearledger;

import static org.assertj.core.api.Assertions.*;

import com.clearledger.Matching.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;

class MatchingTest {
  Row row(String id, String ref, String currency, String amount) {
    return new Row(id, ref, ref, currency, new BigDecimal(amount));
  }

  @Test
  void exact_match_requires_reference_currency_and_balance() {
    var p = row("p", "INV-1", "CAD", "100.00");
    var input =
        new Snapshot(
            List.of(
                row("i1", "INV-1", "USD", "100"),
                row("i2", "INV-2", "CAD", "100"),
                row("i3", "INV-1", "CAD", "100.0")),
            List.of(p));
    assertThat(Matching.match(input, "v1").getFirst().candidates()).containsExactly("i3");
  }

  @Test
  void ambiguous_fallback_never_selects_arbitrarily() {
    var input =
        new Snapshot(
            List.of(row("a", "A", "CAD", "10"), row("b", "B", "CAD", "10")),
            List.of(row("p", "UNKNOWN", "CAD", "10")));
    var d = Matching.match(input, "v2").getFirst();
    assertThat(d.outcome()).isEqualTo("AMBIGUOUS");
    assertThat(d.candidates()).hasSize(2);
    assertThat(Matching.match(input, "v1").getFirst().outcome()).isEqualTo("UNMATCHED");
  }

  @Test
  void partial_payment_does_not_match_full_invoice() {
    var input =
        new Snapshot(List.of(row("a", "A", "CAD", "10")), List.of(row("p", "A", "CAD", "9.99")));
    assertThat(Matching.match(input, "v1").getFirst().outcome()).isEqualTo("UNMATCHED");
  }

  @Test
  void zero_balance_is_settled() {
    assertThat(
            Matching.match(new Snapshot(List.of(), List.of(row("p", "A", "CAD", "0"))), "v1")
                .getFirst()
                .outcome())
        .isEqualTo("SETTLED");
  }

  @Test
  void unique_amount_is_only_a_suggestion() {
    var input =
        new Snapshot(
            List.of(row("a", "A", "CAD", "10")), List.of(row("p", "UNKNOWN", "CAD", "10")));
    assertThat(Matching.match(input, "v2").getFirst().outcome()).isEqualTo("SUGGESTED");
  }

  @Test
  void csv_handles_quoted_commas_escaped_quotes_and_crlf() {
    var rows =
        Csv.parse(
            "reference,customer,currency,amount\r\nI1,\"A, \"\"B\"\"\",CAD,10.00\r\n"
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    assertThat(rows.get(1).get(1)).isEqualTo("A, \"B\"");
  }

  @Test
  void malformed_csv_and_invalid_utf8_rejected() {
    assertThatThrownBy(() -> Csv.parse("a,b\n\"open,b".getBytes()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Csv.parse(new byte[] {(byte) 0xff}))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Csv.parse("a,b\na\n".getBytes()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void money_never_accepts_rounding_negative_or_overflow() {
    for (String s : List.of("1.001", "-1", "0", "1e20", "NaN"))
      assertThatThrownBy(() -> Ledger.money(s)).isInstanceOf(IllegalArgumentException.class);
    assertThat(Ledger.money("10.10")).isEqualByComparingTo("10.10");
  }
}
