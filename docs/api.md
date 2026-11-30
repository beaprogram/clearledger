# API contract

All routes except CSRF and health require an authenticated session. Mutations require the header name/token returned by GET `/api/csrf`. Refresh it after sign-in/out. Errors use HTTP status and Problem Details for application validation; security filter errors may have an empty body.

| Method / route | Input | Permission |
| --- | --- | --- |
| GET /api/csrf | none | Anonymous allowed |
| POST /api/login | URL-encoded username, password + CSRF | Anonymous |
| POST /api/logout | CSRF | Session |
| GET /api/me | none | Session |
| GET /api/workspace | none | Any role |
| POST /api/imports/invoices | multipart field `file` | Analyst, supervisor |
| POST /api/imports/payments | multipart field `file` | Analyst, supervisor |
| POST /api/runs | ruleVersion: v1/v2, replayOf: optional run ID, pauseOnce: boolean | Analyst, supervisor |
| POST /api/proposals | paymentId, reason, lines: [{invoiceId, amount}] | Analyst, supervisor |
| POST /api/proposals/{id}/approve | version, note | Different supervisor |
| POST /api/proposals/{id}/reject | version, note | Different supervisor |
| GET /actuator/health | none | Anonymous allowed; no internal details |

Amounts may be JSON decimal numbers or strings; no client calculation is trusted. All identities come from the server's authentication context. Proposal review requires the version read from the workspace. HTTP 409 means reload before retrying, 422 means correct input or business-rule violation, 401 means sign in, and 403 means insufficient role or invalid CSRF. There are no delete APIs or direct audit mutation APIs.

Reconciliation queues work and returns an ID immediately. Poll workspace for PENDING → RUNNING → COMPLETED/FAILED. A replay returns a new run ID and never changes its source run.
