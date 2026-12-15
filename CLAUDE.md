# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this repository is

A hands-on security workshop ("Craftcode day 3: threat model your way to SecDevOps"). One invoice app is secured step by step; each slide step has its own branch `step-N-start` (only `step-0-start` and `step-1-start` exist so far). Each branch contains the app **with the security deliberately missing**, a `LAB.md` with the DFD, the STRIDE threats and the assignment, red lab tests, and the pipeline checks that prove the fix. Each `step-N-start` already contains the solution of the previous step.

The vulnerabilities are intentional teaching material (IDOR in `InvoiceController`, Text4Shell via `commons-text` 1.9 in `ReminderService`, no audit writes, an over-powered `PROD_DEPLOY_TOKEN` in the `deploy` job, the `dast-runner` password-grant client, demo passwords). Do not "fix" them, upgrade the vulnerable dependency, or make the lab tests green unless the user asks for it: the lab exercise is to do exactly that. When the user is working on the lab, `LAB.md` on the current branch is the spec.

## Commands

All from the repo root unless noted. Needs Docker and JDK 21+.

```bash
docker compose up -d --build --wait                    # whole stack
docker compose up -d --build --force-recreate --wait   # after switching branches
docker compose down -v                                 # clean start, resets DB to demo data
docker compose up -d postgres keycloak                 # infra only, then run API/web locally:

cd invoice-api && ./mvnw spring-boot:run               # API on :18080
cd invoice-web && npm install && npm start             # SPA on :4200, proxies /api to :18080

cd invoice-api && ./mvnw test                          # all tests (lab tests are red on purpose)
cd invoice-api && ./mvnw test -Dtest='Step0*'          # lab tests of this step only
cd invoice-api && ./mvnw test -Dtest='InvoiceApiTest#aliceOpensHerOwnInvoice'   # a single test
cd invoice-web && npx ng build                         # what CI builds for the SPA
```

Pipeline checks, run locally (`checks/run.sh secrets|sca|sast|tests|dast|all`; `dast` needs the stack running, `all` excludes `dast`):

- `secrets`: Gitleaks over the full git history.
- `sca`: CycloneDX SBOM per Maven module (`invoice-api`, and `api-gateway` when it exists), then Trivy on the SBOM, plus Trivy on `invoice-web`; fails on CRITICAL.
- `sast`: Semgrep with only the repo's own rules in `semgrep/`.
- `dast`: `checks/dast.sh`, curl checks against the running stack with real Keycloak tokens.

`checks/run.sh` and `.github/workflows/secdevops.yml` pin the same tool image versions; keep them in sync.

Ports: SPA 4200, API 18080, gateway 18081 (from step 1), Keycloak 18180 (admin/admin), Postgres 15432 (invoices/invoices). Demo users, password = username: `alice` (acme, employee), `bob` (globex, employee), `carol` (acme, employee + admin).

## Architecture

- **invoice-web**: Angular (standalone, zoneless) SPA. Logs in at Keycloak with auth code + PKCE via `angular-oauth2-oidc` (`app.config.ts`), which adds the bearer token to every `/api` call. In Docker, nginx serves it and proxies `/api/` to `invoice-api:18080`; in dev, `proxy.conf.json` does the same.
- **invoice-api**: Spring Boot 4 (Java 21) stateless OAuth2 resource server, package `be.splynter.craftcode.invoice`.
  - Multi-tenancy comes from the token: the `org` claim is the caller's organisation, and every invoice has an `org_id`. `security/CurrentUser` reads `org` and `preferred_username` from the JWT. Ownership checks belong in the query (`InvoiceRepository.findByIdAndOrgId`), answering 404, not 403, for other organisations' invoices.
  - Keycloak puts realm roles in a flat `roles` claim; `SecurityConfig` maps them to `ROLE_<UPPERCASE>` authorities.
  - Schema via Flyway (`db/migration`, `V2__demo_data.sql` holds the demo invoices the tests rely on, e.g. `ACME-2026-001`); Hibernate is `ddl-auto=validate`, so entity changes need a new migration.
  - Configuration comes from env vars with localhost defaults (`DB_URL`, `JWK_SET_URI`, `ISSUER_URI`, `PORT`). Inside Docker the issuer stays `http://localhost:18180/...` while keys are fetched from `keycloak:8080` (`KC_HOSTNAME` + backchannel setting in `docker-compose.yml`).
- **keycloak/realm-invoices.json**: imported at startup; defines the `org` and `roles` protocol mappers, the `invoice-web` public client and the test-only `dast-runner` client.

### Tests

- Tests use in-memory H2 in PostgreSQL mode (`src/test/resources/application-default.properties`) with the same Flyway migrations, so no Docker is needed.
- No Keycloak in tests: `TestUsers.alice()/bob()/user(...)` build JWTs with Spring Security Test's `jwt()` post-processor, carrying the same claims Keycloak would issue.
- `InvoiceApiTest` is the functional baseline and must stay green on every branch. `lab/StepNSecurityTest` holds the lab tests, red on `step-N-start` until the assignment is solved.
- The API Docker image builds with `-DskipTests` because the lab tests are red by design.

### Pipeline mapping

Each job in `.github/workflows/secdevops.yml` is a box of the slides' pipeline, and each check maps to a row of a "From threat to check" table in `LAB.md`. A new security control usually comes with a lab test, a Semgrep rule in `semgrep/java-rules.yml` (with `step` and `stride` metadata) and/or a DAST check in `checks/dast.sh`.
