# ClearLedger engineering rules

- Use fictional data. This is a local single-organization demo; never expose public demo identities as real production auth.
- Amounts use BigDecimal; reject rounding, negative values, over-allocation and currency mismatches.
- Matching suggests candidates only. Changes to balances require an independently approved proposal.
- Preserve proposal → payment → sorted invoice lock order. Approval and audit commit together. Never auto-retry a write as another identity.
- Capture new runs transactionally. Historical snapshots and rule-version meanings are immutable.
- Persist job claims before processing. Run locks and result uniqueness are required for idempotent recovery.
- No CSRF exemptions, auth bypasses or client-supplied actor/role values.
- No paid resources, cloud deployment, GitHub publication or messages without user authorization.
- Run Maven tests, real Oracle tests, UI typecheck/build and the browser workflow before claiming completion. Report unavailable checks honestly.
