# Verification record

Local verification on 2026-11-29, America/Halifax.

| Check | Result |
| --- | --- |
| Java compile + fast tests | 21 passed, H2-generated test schema |
| Real Oracle 23.26.4 | 21 passed, Flyway migration and Hibernate schema validation included |
| Angular strict typecheck | Passed |
| Angular production build | Passed |
| Playwright | 2 passed: full two-user workflow/recovery plus read-only auditor |
| axe | No violations on scanned overview, allocation and mobile audit states after contrast/landmark fixes |
| Complete Docker image | Built and started from the SSD; health reports UP |
| Packaged-image browser tests | 2 passed against http://127.0.0.1:8092, including axe scans |
| GitHub Actions | [View hosted verification runs](https://github.com/beaprogram/clearledger/actions/workflows/ci.yml) |

The backend suite covers invalid CSV atomic rollback, duplicate uploads, changed-reference protection, split allocations, self-review, currency mismatch, rejected proposals, concurrent approvals, over-allocation rollback, snapshot replay, expired-claim recovery, authentication, real session login/logout, CSRF, roles and malformed financial requests.

The browser test checks an analyst proposal and a separate supervisor browser session, approved payment balance, ten-second lease recovery at attempt two, and audit evidence. Desktop and mobile states are scanned. This is not a comprehensive manual accessibility certification.

H2 is fast feedback only and uses Hibernate-generated tables; Oracle runs execute the committed Flyway SQL and validate the schema. Both test configurations are separate from the application schema. The browser walkthrough uses fictional app-schema fixtures and expects a fresh walkthrough dataset.

Known boundaries: local single organization; public fictional demo identities; no live-bank integration; no public cloud deployment; no OS-process-kill recovery automation; no high-volume benchmark claim. A future production release needs individual persistent identities, pagination, TLS, secret management and separate migration/runtime database privileges.

Final manual packaged-app check: replayed the original v1 snapshot under v2. The comparison correctly changed PAY-2003 to AMBIGUOUS and PAY-2004 to SUGGESTED while preserving the source run. The app is left running on loopback port 8092 with fictional walkthrough data. This verification used local containers.
