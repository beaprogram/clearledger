# Architecture and decisions

## Boundaries

One Spring Boot API serves a single local operations organization. The Angular SPA uses a same-origin session. A scheduled worker in the API process consumes persisted reconciliation runs. A separate worker deployment is deliberately deferred: correctness does not depend on an in-memory queue, and separating processes before load evidence would add operations work without improving this demo.

```mermaid
flowchart LR
  U[Angular operations desk] -->|session + CSRF| A[Spring Boot API]
  A -->|JPA transactions| O[(Oracle)]
  W[Scheduled worker] -->|claim / lease / commit| O
  O --> S[Frozen input snapshot]
  S --> M[Versioned pure matching]
  M --> R[Candidate decisions]
  R --> U
```

## Import integrity

Strict UTF-8 CSV parsing accepts quoted commas/newlines and escaped quotes, rejects malformed quoting, and bounds rows and bytes. Each import has a SHA-256 content fingerprint and type. Batch constraints make concurrent identical imports converge to one committed batch; a racing caller may receive a conflict and can retry to obtain the original result. Unique business references never overwrite data. Any validation failure rolls the entire transaction back, including earlier rows and audit writes.

## Money and independent review

Amounts are BigDecimal at scale two, bounded to 12 integer digits. Oracle NUMBER columns retain exact values. UI formatting is display-only. A proposal contains requested invoice allocations but reserves no balances. Review locks proposal → payment → invoices sorted by ID, rechecks all balances/currencies, then updates invoice/payment totals and status with its audit entry in one transaction. A failure after any update rolls back everything. The same actor cannot propose and review; a schema constraint also protects this separation.

Pessimistic locks prevent simultaneous conflicting approvals. Version checks give stale callers a useful 409. Deadlocks/lock timeouts return conflict responses; callers reload rather than blindly retry writes.

## Explainability and reproducibility

One UNION ALL query captures invoice and payment balances at the same Oracle statement SCN into a persisted JSON snapshot. This avoids inconsistent reads across separate SELECTs without Oracle SERIALIZABLE write conflicts. v1 requires reference, amount and currency agreement. v2 adds amount/currency fallback candidates, with explicit human-review language. Ambiguous candidates are never selected arbitrarily. Results are suggestions; approval is a separate operation against live balances. Historical replays copy the exact snapshot but may use another rule version. Rule versions must not be silently edited after historical use; introduce a new version instead.

## Recovery

Claim and process are separate transactions. A durable RUNNING claim has a ten-second lease. A restarted scheduler can reclaim it after expiry. Processing locks the run and commits all decisions plus COMPLETED and audit together. `(run_id,payment_id)` uniqueness is defense in depth. Recovery is at-least-once execution with one committed result per run/payment—not a claim of exactly-once message delivery.

The demo pause returns after claiming and leaves the persisted lease to expire. Tests advance the lease to validate recovery without sleeping. Failed jobs retain their snapshots for replay. A separate-process kill test is not yet automated.

## Security and scope

Session auth, plain session CSRF token fetched explicitly by SPA, token refreshed after sign-in/out, role checks on write endpoints, HttpOnly/SameSite Strict cookies, CSP and default Spring Security response headers. Demo account passwords are intentionally public and stored only as BCrypt hashes in memory at runtime. All data is fictional. No CORS wildcard or CSRF exemptions.

This release is local and single-organization. Whole-workspace reads are deliberately bounded by local demo usage; large-production datasets need cursor pagination and server-side filters. No public-hosting or compliance claims are made.

## Technology choices

Spring Boot 3.5 is a maintained line compatible with the installed Java 25 toolchain while targeting Java 21 bytecode. Angular 22.3 is compatible with installed Node 24.22 and TypeScript 6. npm dependencies are pinned with a lockfile; Java dependencies are managed by the fixed Spring Boot BOM. Oracle Free runs locally on ARM64 and in Linux CI; no paid cloud database is necessary.
