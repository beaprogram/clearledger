package com.clearledger;

import java.math.BigDecimal;
import java.util.*;

/** Pure matching. Suggestions never move money or approve allocations. */
final class Matching {
  record Row(
      String id,
      String reference,
      String invoiceReference,
      String currency,
      BigDecimal remaining) {}

  record Snapshot(List<Row> invoices, List<Row> payments) {}

  record Decision(String paymentId, String outcome, String explanation, List<String> candidates) {}

  static List<Decision> match(Snapshot input, String version) {
    if (!Set.of("v1", "v2").contains(version))
      throw new IllegalArgumentException("Unsupported rule version");
    return input.payments.stream()
        .map(
            p -> {
              if (p.remaining.signum() == 0)
                return new Decision(
                    p.id,
                    "SETTLED",
                    "Payment has no unallocated balance in this snapshot.",
                    List.of());
              var exact =
                  input.invoices.stream()
                      .filter(
                          i ->
                              i.remaining.signum() > 0
                                  && i.currency.equals(p.currency)
                                  && i.remaining.compareTo(p.remaining) == 0
                                  && i.reference.equals(p.invoiceReference))
                      .toList();
              var candidates = exact;
              String rule = "Reference, currency and outstanding amount agree.";
              if (exact.isEmpty() && version.equals("v2")) {
                candidates =
                    input.invoices.stream()
                        .filter(
                            i ->
                                i.remaining.signum() > 0
                                    && i.currency.equals(p.currency)
                                    && i.remaining.compareTo(p.remaining) == 0)
                        .toList();
                rule =
                    "Amount and currency agree; invoice reference is missing or different. Human"
                        + " review required.";
              }
              String outcome =
                  candidates.size() == 1
                      ? (exact.isEmpty() ? "SUGGESTED" : "EXACT")
                      : candidates.size() > 1 ? "AMBIGUOUS" : "UNMATCHED";
              if (candidates.size() > 1)
                rule =
                    "Multiple invoices satisfy the rule. No candidate was selected automatically.";
              if (candidates.isEmpty())
                rule =
                    "No invoice satisfies this rule. Investigate partial, split or currency"
                        + " differences.";
              return new Decision(p.id, outcome, rule, candidates.stream().map(Row::id).toList());
            })
        .toList();
  }
}
