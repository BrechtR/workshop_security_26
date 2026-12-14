# Lab, version 0: internal, so safe?

> Slides: "Version 0: internal, so safe?" up to "Version 0: from threat to check".

## 1. Draw it: what we have

Employees of our customers (acme, globex, ...) use the Angular app to manage their invoices.
Everything runs "inside": the corporate LAN and our server zone.

```
 Corporate LAN          |  Server zone (datacenter)                        |  SaaS
                        |                                                  |
 [Employee (browser)] --+--> (Invoice API, Spring Boot) ---SQL---> [Invoice DB] 
                        |          ^                                       |
                        |          | deploy                       OIDC/JWKS|
                        |   (CI/CD pipeline)                               +--> [Identity provider]
```

- The Angular app logs in at Keycloak (authorization code + PKCE) and calls the API with a bearer token.
- The token contains the user's organisation in the `org` claim.
- Each invoice belongs to one organisation (`org_id`).

## 2. What can go wrong?

| STRIDE | Threat | Where |
|---|---|---|
| S | A phished employee's session is reused from another machine | Employee → API |
| T | A poisoned dependency ends up in the build | CI/CD → API |
| R | An employee edits an invoice and denies it: no audit log | Invoice API |
| I | Any logged-in employee reads every customer's invoice (IDOR) | API → DB |
| I | The API fetches a URL from input and reaches internal systems (SSRF) | Invoice API |
| D | One unpaged "export all invoices" brings the API down | Employee → API |
| E | The pipeline token can deploy anything to production | CI/CD → API |

## 3. What are we going to do about it? Your assignment

Run the lab tests first and see them fail:

```bash
cd invoice-api
./mvnw test -Dtest='Step0*'        # Windows: mvnw.cmd test -Dtest=Step0*
```

### Task 1 · I · IDOR → ownership in the query

> Requirement: *The API shall return an invoice only when it belongs to the caller's organisation.*

Log in as `alice`, open an invoice and look at the URL. Now log in as `bob` (globex) and change the id in the URL.

- Look at `InvoiceController`. The list is filtered on the organisation. Are the other endpoints?
- Fix `get`, `update`, `send` and `reminder`. The repository already has `findByIdAndOrgId`.
- Answer with **404**, not 403: do not tell the caller that the invoice exists.

Tests: `bobCannotReadAnInvoiceOfAcme`, `bobCannotReadTheReminderOfAcme`, `bobCannotChangeAnInvoiceOfAcme`, `bobCannotSendAnInvoiceOfAcme`.

### Task 2 · R · no audit log → audit trail

> Requirement: *When an employee changes an invoice, the API shall log who, what and when.*

- `AuditEntry` and `AuditRepository` exist, but nobody writes to them.
- Write an entry for `INVOICE_CREATED`, `INVOICE_UPDATED` and `INVOICE_SENT`, with the user and the organisation from the token.

Tests: `changingAnInvoiceWritesAnAuditEntry`, `creatingAndSendingWriteAuditEntries`.

### Task 3 · T · poisoned dependency → dependency scanning

> Requirement: *The build shall fail on a dependency with a known critical vulnerability.*

Run the SCA check (Docker needed):

```bash
checks/run.sh sca
```

1. Which dependency does Trivy flag, and why is it critical?
2. Try it in the app: put `${dns:address|localhost}` in the notes of an invoice and click *Preview reminder*.
   What else could an attacker put there? (Think `${url:...}`, `${env:...}`, `${file:...}`.)
3. Upgrade the dependency. Is the SCA check green? Is the test `reminderDoesNotLeakSystemProperties` green?
4. Upgrading closes the CVE, but `${sys:...}` and `${env:...}` still work. Fix the root cause in `ReminderService`:
   user input must never be evaluated as a template.
5. Run `checks/run.sh sast`: the Semgrep rule in `semgrep/java-rules.yml` flags the interpolator. Green now?

Tests: `reminderDoesNotExecuteLookupsFromUserInput`, `reminderDoesNotLeakSystemProperties`.

### Task 4 · E · all-powerful pipeline token → OIDC deploy, protected environment (discussion)

> Requirement: *Production deployments shall use short-lived credentials and require approval.*

Open `.github/workflows/secdevops.yml` and look at the `deploy` job.

- Who can read `PROD_DEPLOY_TOKEN`? What can it do? How long does it live?
- Change the job so that it runs in a GitHub **environment** `production` (with required reviewers)
  and gets a short-lived cloud credential via **OIDC** (`permissions: id-token: write`) instead of a stored secret.
- What still needs to be configured on the cloud side?

## 4. Did we do a good job? Check

| Threat → control | Requirement | Check |
|---|---|---|
| I · IDOR → ownership in the query | Return an invoice only when it belongs to the caller's organisation | Lab tests + `checks/dast.sh` (bob → acme invoice: 404) |
| T · poisoned dependency → dependency scanning | The build fails on a known critical vulnerability | `checks/run.sh sca` (Trivy) |
| R · no audit log → audit trail | Log who, what and when on every change | Lab tests |
| E · all-powerful token → OIDC, protected environment | Short-lived credentials and approval | Review of the workflow |

You are done when:

```bash
cd invoice-api && ./mvnw test     # all green
cd .. && checks/run.sh sca        # no CRITICAL
checks/run.sh sast                # no findings
```

## Extra, if you are fast

- The STRIDE table also has an **SSRF** and an **unpaged export**. Where would they show up in this code later? (Steps 4 and 7.)
- Is a 404 for someone else's invoice enough? What would you log when it happens? (Step 6.)
