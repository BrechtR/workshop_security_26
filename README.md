# Craftcode day 3: threat model your way to SecDevOps

One app, secured step by step. This is the invoice app from the day 3 slides:
an Angular SPA, a Spring Boot Invoice API, PostgreSQL and Keycloak as identity provider.

Every step of the slides adds a feature, and with it new trust boundaries and new threats.
You get one branch per step. Each branch contains:

- the app with the new feature, **with the security still missing**;
- `LAB.md`: the DFD change, the STRIDE threats and your assignment;
- lab tests (in `invoice-api/src/test/java/.../lab/`, and from step 2 also in the other components) that are **red** until you fix the code;
- the pipeline checks that prove the fix ("From threat to check").

## The steps

| Branch | Slides | Feature | You secure |
|---|---|---|---|
| `step-0-start` | Version 0 | Internal app for employees | IDOR, audit trail, a poisoned dependency, the deploy token |
| `step-1-start` | Step 1 | The API goes public: partners, API gateway | BOLA, mass assignment, rate limiting, function level authorization |
| `step-2-start` | Step 2 | A mobile app for customers | No secret in the app (PKCE), TLS only, roles from the token, a quota per user |
| `step-3-start` | Step 3 | Live notifications over WebSockets | Origin check, authorization per subscription and per message, message validation and limits |
| `step-4-start` | Step 4 | PDFs in a serverless function | Validate every event, no external resources in the renderer, requester in the log, IaC scan of the cloud side |
| `step-5-start` | Step 5 | OAuth/OIDC and mTLS between services | Audience check, only the gateway's certificate for partner calls, mTLS gateway → API, log the calling service |
| `step-6-start` | Step 6 | Would we notice? Logging and detection | Structured logging, security events, no tokens in logs, IaC scan of log store, collector and alert rules |
| `step-7-start` | Step 7 | Back to the data store | Bound parameters, sort allowlist, paging with a maximum, least-privilege database accounts, append-only audit |

Each `step-N-start` already contains a solution of the previous step,
so you can always continue with the next step, also if you did not finish.

```bash
git switch step-0-start
```

## What you need

- **Docker** (Docker Desktop, Rancher Desktop or Podman with compose)
- **JDK 21 or newer** to run the tests and the API from your IDE
- Optional: **Node.js 24** if you want to run the Angular app outside Docker
- Git Bash on Windows for the scripts in `checks/`

## Run it

Everything in containers:

```bash
docker compose up -d --build --wait
```

| What | URL |
|---|---|
| Angular app | http://localhost:4200 |
| Invoice API | http://localhost:18080/api/invoices |
| API gateway (from step 1) | http://localhost:18081/api/partner/invoices |
| Keycloak admin console | http://localhost:18180 (admin / admin) |
| PostgreSQL | localhost:15432 (invoices / invoices) |

Or only the infrastructure in Docker, and the API and web app on your machine (faster while coding):

```bash
docker compose up -d postgres keycloak
cd invoice-api && ./mvnw spring-boot:run      # Windows: mvnw.cmd spring-boot:run
cd invoice-web && npm install && npm start    # http://localhost:4200
```

From step 1 the gateway needs Redis (`docker compose up -d redis`), from step 4 the PDF function too.
From step 5 the services use certificates of a small internal CA: run `certs/generate.sh` once (needs `keytool`
from your JDK; in Git Bash on Windows too). Docker compose makes them itself.

### Demo users

Password = username. These are test accounts of the local demo realm only.

| User | Organisation | Roles |
|---|---|---|
| `alice` | acme | employee |
| `bob` | globex | employee |
| `carol` | acme | employee, admin |

## Work on a step

1. `git switch step-N-start` and read `LAB.md`.
2. Run the lab tests and see them fail:
   ```bash
   cd invoice-api && ./mvnw test
   cd api-gateway && ./mvnw test      # from step 2
   ```
3. Fix the code until the tests and the checks in `checks/` are green.
4. Optional: push your branch to your own fork and watch the pipeline in GitHub Actions.

## The pipeline

`.github/workflows/secdevops.yml` follows the pipeline of the slides:

| Box in the slides | Job | Tool |
|---|---|---|
| Secret scan | `secret-scan` | Gitleaks |
| SCA + SBOM | `sca` | CycloneDX (SBOM), Trivy |
| SAST | `sast` | Semgrep with our own rules in `semgrep/` |
| Tests in the PR build | `tests` | JUnit, Spring Security Test |
| Build image + container scan | `image` | Docker, Trivy |
| Deploy to test + DAST | `dast` | docker compose, `checks/dast.sh` |
| Approval + deploy | `deploy` | GitHub environments |

Every check also runs locally: see [checks/README.md](checks/README.md).

## Troubleshooting

- **Port already in use.** The stack uses 4200, 15432, 18080, 18081 and 18180. Stop what uses them,
  or change the left side of the port mapping in `docker-compose.yml`.
- **Keycloak is slow the first time.** On a busy laptop it can take 1 to 2 minutes before it is healthy.
  `docker compose up --wait` waits for it.
- **After switching branches**, rebuild and recreate the containers, so you run the code of this branch:
  ```bash
  docker compose up -d --build --force-recreate --wait
  ```
- **Clean start** (also resets the database to the demo data): `docker compose down -v`.
- **Disk space.** Images, the Maven and npm caches and the Trivy database together take a few GB.
  `docker system prune` cleans up old images.
