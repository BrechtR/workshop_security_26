# Lab, step 4: PDFs in a serverless function

> Slides: "Step 4: serverless PDF generation" up to "Step 4: from threat to check".
> This branch contains a solution of step 3. Its tests stay green.

## 1. Draw it: what is new

Rendering an invoice PDF is slow and comes in bursts (month end). The API puts a job on a queue,
a **serverless function** renders the PDF and stores it in **blob storage**.

```
 Server zone                         |  Cloud account (FaaS)
                                     |
 (Invoice API) --"render PDF" event--+--> [pdf-jobs queue] ---trigger---> (PDF function) · NEW
   POST /api/invoices/{id}/pdf       |                                         |
                                     |                        [Invoice PDFs] <-+  blob storage
                                     |                   (cloud metadata service: credentials of the role)
```

| New in the code | What it does |
|---|---|
| `invoice-api/.../pdf/PdfJobQueue` + `POST /api/invoices/{id}/pdf` | Puts a job on the queue and answers 202 right away. |
| `pdf-function/` | The function: a Spring Cloud Function `Function<String, PdfDocument>`. Deployable to AWS Lambda. |
| `pdf-function/.../LocalQueueTrigger` | Plays the cloud platform on your laptop: Redis list `pdf-jobs` = queue, folder `/blob` = bucket. Not part of the function. |
| `infra/pdf-function.tf` | The cloud side: queue, queue policy, function role, the function itself. Not applied: the IaC scan reads it. |
| `fake-metadata` in `docker-compose.yml` | Plays the cloud metadata service (`169.254.169.254`): what an SSRF would reach. |

Try it: `docker compose up -d --build --wait`, log in as alice, then
`curl -X POST -H "Authorization: Bearer $TOKEN" localhost:18080/api/invoices/1/pdf` and
`docker compose exec pdf-function ls -R /blob`.

## 2. What can go wrong?

The function trusts its trigger. No firewall, no gateway: the event is the only input.

| STRIDE | Threat | Where |
|---|---|---|
| S | Anybody who can reach the queue sends fake jobs | API → queue |
| T | A crafted event: path traversal, HTML injection | Queue → function |
| R | No trace of who requested a PDF | Function |
| I | SSRF: the renderer fetches `http://169.254.169.254/...` and the credentials end up in the PDF | Function → metadata service |
| I | A broad role: the function reads every customer's PDFs | Function → blob storage |
| E | Secrets in plain environment variables | Function configuration |
| D | Denial of wallet: a flood of events scales the function, and your bill | Queue → function |

## 3. What are we going to do about it? Your assignment

```bash
checks/run.sh tests-in-docker          # or: cd pdf-function && ./mvnw test -Dtest='Step4*'
checks/run.sh iac
```

### Task 1 · T · a crafted event → validate every event (stop 2: distrust the event)

> *The function shall validate every message against a schema before use.*

- `PdfFunctions` reads the JSON into `PdfJob` and uses it as it is: "it comes from our own API".
  Only if the queue policy is right, and only until someone replays a message from the dead-letter queue.
- Add Bean Validation to `PdfJob` (required fields, an `orgId` and `number` that are safe in a path, sizes)
  and validate in the function before you render. Reject, do not repair.
- The template puts the fields into HTML as they are. Escape them (`&`, `<`, `>`, `"`, `'`).

Tests: `anEventWithPathTraversalIsRejected`, `anEventWithoutRequesterIsRejected`, `htmlInTheEventIsPrintedAsText`.

### Task 2 · I · SSRF from the renderer → no external resources (stop 2)

> *The PDF renderer shall not load any external resource.*

- The notes of an invoice are HTML in the PDF. An `<img src="http://169.254.169.254/latest/meta-data/...">`
  makes the function fetch the credentials of its own role. Escaping (task 1) closes this hole for the notes.
  Close it for the renderer too: the next template change opens it again.
- `PdfRendererBuilder.useUriResolver(...)` decides what the renderer may load. Return `null` for every
  URI: no external resources at all. Want a logo? Embed it in the function (a `data:` URI or a classpath resource).

Test: `theRendererLoadsNoExternalResource`. DAST: "SSRF: the PDF function loads no external resource".

### Task 3 · R · no trace → the requester in every event (stop 1)

> *Every PDF job shall log the requesting user ID from the event.*

- The API puts `requestedBy` in the event. The function ignores it. Log invoice number, organisation and
  requester for every job, with parameters (not string concatenation).

Test: `everyJobLogsTheRequester`.

### Task 4 · S, I, E, D · the cloud side → fix the IaC (stops 1 and 3)

`checks/run.sh iac` runs our own Semgrep rules on `infra/pdf-function.tf`. Make it green.

| Rule | Requirement |
|---|---|
| `queue-open-to-everybody` | *Only the Invoice API role shall be able to send PDF jobs.* Use `var.api_role_arn`. |
| `function-role-with-wildcard` | *One role per function, limited to its own folder.* `s3:PutObject` on `pdfs/*` of this bucket. |
| `secret-in-function-environment` | *No secrets in environment variables.* An `aws_secretsmanager_secret` and read access to that one secret. |
| `function-without-concurrency-limit`, `function-timeout-too-long` | *Limit concurrency, timeout and budget.* |

## 4. Did we do a good job? Check

| Threat → control | Requirement | Check |
|---|---|---|
| S · fake jobs → only the API role may send | Only the Invoice API role sends | IaC scan |
| T · crafted event → validate every event | Validate against a schema | Lab tests |
| R · no trace → requester in every event | Log the requesting user | Lab test |
| I · SSRF → no external resources | The renderer loads nothing external | Lab test + DAST |
| I · broad role → one role per function | Limited to its own folder | IaC scan |
| E · secrets in env → secrets manager | No secrets in environment variables | IaC scan |
| D · denial of wallet → concurrency, timeout, budget | Limits on the function | IaC scan (+ a budget alert) |

You are done when the tests, `checks/run.sh iac`, `checks/run.sh sast` and `checks/run.sh dast` are green.

## Extra, if you are fast

- **D · budget:** add an `aws_budgets_budget` with an alert at 80 %. Who gets the mail, and who may stop the function?
- **T · dead-letter queue:** a job that fails 3 times goes to `pdf-jobs-dead`. Who looks at it?
  What happens when someone replays all of it? (Your validation from task 1 runs again: good.)
- **I · signed URLs:** the user downloads the PDF from blob storage. With a public bucket? Give the API a
  short-lived signed URL per download instead.
