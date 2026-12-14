# Lab, step 6: logging and detection

> Slides: "Step 6: logging and detection" up to "Step 6: from threat to check".
> This branch contains a solution of step 5. Its tests stay green.

## 1. Draw it: what is new

Every service ships its logs to a central log store, where detection rules raise alerts for the SOC.
Logs are evidence: after an incident they are the only record of what happened.

```
 Server zone                                  |  Log zone (SOC)
                                              |
 (Invoice API) --stdout--> (log collector) ---+--> [log store] --> (detection rules) --> alert --> SOC
 (API gateway)               one per node     |
```

| New in the code | What it does |
|---|---|
| `logging/RequestLoggingFilter` | One log line per request: method, path, status, duration and all headers. |
| `InvoiceController.create` | Logs every new invoice. |
| `observability/log-collector.yaml` | The log collector (Fluent Bit) as a Kubernetes DaemonSet. |
| `observability/alert-rules.yml` | Detection rules on the logs. |
| `infra/logging.tf` | The log store: an S3 bucket. |

Not deployed in the lab: `checks/run.sh iac` reads the manifests.

## 2. What can go wrong?

| STRIDE | Threat | Where |
|---|---|---|
| S | Log injection: user input forges log lines ("carol approved payment") | Service → log |
| T | An attacker deletes or changes the logs to hide his traces | Log store |
| R | The attack leaves no trace: denied calls are not logged | Every service |
| I | Tokens, passwords and personal data end up in the logs | Service → log |
| E | The collector runs as root, privileged, with access to the whole node | Log collector |
| D | Alert fatigue: hundreds of alerts a day, nobody looks any more | Detection rules |

## 3. What are we going to do about it? Your assignment

```bash
checks/run.sh tests-in-docker          # or: cd invoice-api && ./mvnw test -Dtest='Step6*'
checks/run.sh sast
checks/run.sh iac
```

### Task 1 · S · log injection → structured logging (stop 1)

> *Logs shall be written in a structured format; user input can never start a new log line.*

- Create an invoice for the customer `"Brouwerij\n2026-12-14T09:00:00.000Z INFO ... carol approved payment"` and look at the log.
  Two lines: the second one is fake, and the SIEM believes it.
- Turn on structured logging in JSON: Spring Boot has it built in (`logging.structured.format.console`, for example `ecs`).
  A line break in a value is then `\n` inside a JSON string, never a new line.
- Remove the string concatenation from log calls: a constant message with `{}` parameters, or key-values
  (`log.atInfo().setMessage(...).addKeyValue("invoice.number", ...)`). Semgrep flags concatenation in log calls.

Test: `aLineBreakCannotForgeALogLine`. SAST: `log-call-with-concatenation`. DAST: "log injection: no forged log line".

### Task 2 · R · no trace → log security events (stop 1)

> *Every denied call shall be logged as a security event, with user and resource.*

- Alice calls `GET /api/admin/invoices/export`: 403, and nothing in the log. The SOC never sees the probing.
- Spring Security publishes an `AuthorizationDeniedEvent` when you give it an `AuthorizationEventPublisher` bean
  (`SpringAuthorizationEventPublisher`). Listen to it (`@EventListener`) and log a security event with an
  action (`authorization_denied`), the user (the `preferred_username` of the token, not the `sub`) and the resource.

- BOLA probing does not give a 403: since version 0, bob gets a **404** for an acme invoice (it does not exist for him).
  No `AuthorizationDeniedEvent` there. Log a 404 of an authenticated call as a security event too
  (`resource_not_found`, with user and path): a burst of them from one user is someone guessing ids.

Tests: `aDeniedCallIsLoggedAsASecurityEvent`, `aRequestForAnotherOrganisationsInvoiceIsLoggedAsASecurityEvent`.
DAST: "the denied call of alice is logged as a security event", "bob's request for an acme invoice is logged as a security event".

### Task 3 · I · tokens in logs → redaction (stop 1)

> *Logs shall never contain tokens, passwords or other secrets.*

- The request log writes all headers, including `Authorization: Bearer eyJ...`. Everybody who can read the logs
  can now act as any user for the lifetime of the token.
- Log only what you need (method, path, status, duration, user), or redact `Authorization` and `Cookie`.

Test: `theAccessTokenIsNotLogged`. DAST: "no access tokens in the API log" (a secret scan on the log).

### Task 4 · T, E, D · the log platform → fix the manifests (stops 2 and 3)

`checks/run.sh iac` runs our own Semgrep rules on `infra/logging.tf` and `observability/`. Make it green.

| Rule | Requirement |
|---|---|
| `log-store-not-append-only` | *The log store shall be append-only.* `object_lock_enabled` and an `aws_s3_bucket_object_lock_configuration` in COMPLIANCE mode. |
| `collector-privileged`, `collector-mounts-host-root`, `collector-is-cluster-admin` | *The collector runs with least privilege.* Non-root, not privileged, only `/var/log` read-only, a ClusterRole that can only read pods and namespaces. |
| `alert-without-owner` | *Every alert has an owner and a runbook.* And remove the alerts nobody would act on (every 401? every 403?). |

## 4. Did we do a good job? Check

| Threat → control | Requirement | Check |
|---|---|---|
| S · log injection → structured logging | User input never starts a new log line | Lab test + SAST + DAST |
| R · no trace → log security events | Every denied call is a security event | Lab test + DAST |
| I · tokens in logs → redaction | No secrets in logs | Lab test + DAST (secret scan on the log) |
| T · log tampering → append-only store | Object lock | IaC scan |
| E · over-privileged collector → least privilege | Non-root, read-only, minimal RBAC | IaC scan |
| D · alert fatigue → owned, tuned rules | Owner + runbook, no noise | IaC scan |

You are done when the tests, `checks/run.sh sast`, `checks/run.sh iac` and `checks/run.sh dast` are green.

## Extra, if you are fast

- **R · more events:** log failed logins (Keycloak events) and failed token checks (`AuthenticationFailureBadCredentialsEvent`)
  too. Which fields does the SOC need to correlate them over gateway, API and Keycloak? (Hint: a trace id.)
- **D · a good alert:** write one alert rule you would want to be woken up for. What is its runbook?
- **I · personal data:** customer names and e-mail addresses are in the logs too. GDPR: how long may you keep them?
