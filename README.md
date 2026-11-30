# ClearLedger

[![ClearLedger verification](https://github.com/beaprogram/clearledger/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/beaprogram/clearledger/actions/workflows/ci.yml)

**Payment reconciliation with explainable decisions, independent approval and recoverable processing.**

A local portfolio application for a fictional Canadian operations team. Import invoices and settlement files, investigate mismatches, propose split allocations, and approve them as a different person. Replay frozen reconciliation inputs to compare rule versions or demonstrate recovery after an interrupted job claim.

## Run locally

Requirements: Java 21–25, Maven 3.9+, Node 24.15+ and Docker with at least 4 GiB available. On this Mac, use the isolated runtime:

```sh
colima start --profile clearledger --cpu 2 --memory 4
export DOCKER_HOST="unix://$HOME/.colima/clearledger/docker.sock"
docker compose up -d oracle
# Wait until Oracle is healthy (first initialization may take several minutes).
docker compose ps
```

Then in two terminals, from this directory:

```sh
# Backend
mvn -f backend/pom.xml spring-boot:run
```

```sh
# Frontend
cd frontend
npm ci
npm start
```

Open **http://127.0.0.1:4202**. The frontend proxies `/api` to port 8092, preserving same-origin session cookies. Alternatively, `docker compose up --build -d` builds one application image serving the Angular UI at **http://127.0.0.1:8092**. Docker database ports and app ports bind only to loopback.

## Demo identities

All passwords are `ClearDemo!2026`. These are intentionally public, local fictional identities—not production authentication.

| Username | Role | Permissions |
| --- | --- | --- |
| alex | Analyst | Import, reconcile, propose |
| morgan | Supervisor | Analyst actions plus independent review |
| jordan | Supervisor | Second independent reviewer |
| casey | Auditor | Read-only workspace and history |

Choose **Load fictional walkthrough** on Overview. The provided fixtures create seven invoices and five payments. Re-loading the same fixtures is idempotent.

## Three-minute walkthrough

1. Sign in as Alex. Load the walkthrough and open Reconciliation. PAY-2001 is an exact candidate; matching has not moved any balances.
2. Investigate PAY-2002. Allocate CAD 600 to INV-1002 and CAD 400 to INV-1003; enter the evidence and submit.
3. Sign out and enter as Morgan. Open Approvals, record an independent review note and approve. PAY-2002 now has zero remaining balance.
4. Open Replay lab. Queue a run with the interruption checkbox. The worker pauses after its first durable claim; after the ten-second lease expires, it completes on attempt two.
5. Replay an earlier run with v2. PAY-2003 has two amount-only candidates (ambiguous); PAY-2004 gets a CAD candidate rather than incorrectly matching its USD invoice reference.
6. Open Audit trail to inspect the proposal, review and recovery evidence.

A supervisor can propose, but cannot review their own proposal. An auditor cannot import, propose or review, even by calling the API directly.

## Verification

```sh
# Fast business, HTTP-security and database tests (H2-generated test schema)
mvn -f backend/pom.xml test

# Same integration tests against real Oracle, using a separate test schema:
./scripts/test-oracle.sh

# Frontend
cd frontend
npm ci
npm run typecheck
npm run build
npx playwright install chromium
# Run backend and frontend before this. Use a fresh demo database for the workflow fixture.
npm test
```

See [docs/verification.md](docs/verification.md) for actual results and limitations. The H2 run is fast feedback; the Oracle run validates Flyway and Hibernate against the target database. GitHub Actions runs the backend, frontend, and browser checks. The badge at the top links to the current status.

## Stack and structure

- Java 21 language target, Spring Boot 3.5.16, Spring Security, Hibernate/JPA, Flyway.
- Angular 22.3.0 and TypeScript 6, exact npm versions plus lockfile.
- Oracle Database Free 23.26.4, pinned container digest.
- `backend/.../Matching.java`: pure versioned matching rules.
- `Ledger.java`: transactional imports, proposals, approvals and persisted job processing.
- `Api.java` and `Security.java`: HTTP contract, role enforcement, session auth and CSRF.
- `frontend/src/app`: accessible operations workspace and typed API client.
- `samples`: fictional, inspectable fixtures.

## Correctness guarantees

- Monetary arithmetic is decimal, positive and at most two decimal places. CAD, USD and EUR are kept separate.
- A payment or invoice balance cannot be over-allocated; database check constraints provide an additional guard.
- Imports are atomic. Identical bytes and record type return the previous batch; changed files never overwrite references.
- Suggestions do not allocate funds. Every allocation requires an independently approved proposal.
- Approval takes a proposal lock, a payment lock and invoice locks in deterministic ID order; it rechecks current balances. All updates and audit entries commit together.
- Historical snapshots are retained; a replay reads the original snapshot rather than current balances.
- Persisted job claims expire after ten seconds. Result uniqueness and run locks prevent duplicate committed results.
- Cookies are HttpOnly and SameSite Strict. All modifying requests—including login and logout—require CSRF tokens. Browser tokens stay in memory.

## Deliberate boundaries

This is a **local, single-organization simulation**. It does not connect to a bank, execute payments, certify ISO 20022 compliance, implement foreign-exchange conversion or provide regulated financial services. The CSV format is deliberately small; its meaning is documented in the UI. Audit entries are append-only through application APIs, not tamper-proof against database administrators.

Demo identities are in-memory and shared across local browsers; no public hosting should use them. The app intentionally refuses startup with `DEMO_ENABLED=false` until a real identity-provider integration is implemented. Production needs individual identities, TLS, separate migration/runtime privileges, persistent secret management, request limits and paginated server queries. There are no paid cloud resources or AWS deployment claims.

The recovery lab simulates an interruption after a persisted claim; it does not kill an OS process. The integration tests additionally verify expiration and idempotent processing directly.

## Stop and preserve data

```sh
docker compose stop
colima stop --profile clearledger
```

Do not use `docker compose down -v` unless you intend to discard the demo database. No cleanup of unrelated Docker resources is required.

![ClearLedger operations desk](docs/images/desktop-overview.jpg)

Mobile audit evidence is available in `docs/images/mobile-audit.png`.
