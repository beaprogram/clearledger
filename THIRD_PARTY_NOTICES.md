# Third-party components

ClearLedger's application source is MIT licensed. Dependencies retain their own licenses; the application license does not relicense them.

- Spring Boot / Spring Security / Spring Framework — Apache-2.0.
- Hibernate ORM — LGPL-2.1-or-later; used as an unmodified library.
- Flyway Community — Apache-2.0; the Oracle module follows its published distribution terms.
- Oracle JDBC and Oracle Database Free — Oracle's published license terms, separate from this project. Local developer/demo usage is the target; verify current terms before redistribution or production use.
- Angular, RxJS, TypeScript — their respective published licenses (MIT/Apache-2.0 as applicable).
- Playwright, axe-core — test tooling under their published licenses; not shipped as app runtime dependencies.

Exact npm dependency versions and integrity hashes are in `frontend/package-lock.json`. Maven versions are inherited from the fixed Spring Boot 3.5.16 BOM. Angular production output includes its generated `3rdpartylicenses.txt`.
