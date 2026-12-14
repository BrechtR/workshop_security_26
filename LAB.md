# Lab, step 1: the API goes public

> Slides: "Step 1: the API goes public" up to "Step 1: from threat to check".
> This branch contains a solution of version 0. Its tests stay green.

## 1. Draw it: what is new

The ERP systems of our customers push and read invoices over the internet.
They come in through a new **DMZ** with an **API gateway** and authenticate with **client credentials**.

```
 Internet  · NEW           |  DMZ  · NEW                |  Server zone (datacenter)
                           |                            |
 [Partner ERP] --HTTPS-----+--> (API gateway) ----------+--> (Invoice API) ---SQL---> [Invoice DB]
   client cred. token      |     + Redis (quota)        |         ^
                           |                            |         |
 Corporate LAN: [Employee (browser)] -------------------+---------+
```

| New in the code | What it does |
|---|---|
| `api-gateway/` | Spring Cloud Gateway on port 18081. Checks the token, routes `/api/**` to the Invoice API. |
| `PartnerInvoiceController` | `GET/POST /api/partner/invoices` for the ERP systems. |
| `AdminController` | `/api/admin/...`: an export and the audit trail for our own administrators. Not in the UI. |
| Keycloak | Clients `partner-acme-erp` and `partner-globex-erp` (client credentials), realm role `partner`. |

Try the public API:

```bash
docker compose up -d --build --wait
TOKEN=$(curl -s -X POST http://localhost:18180/realms/invoices/protocol/openid-connect/token \
  -d grant_type=client_credentials -d client_id=partner-globex-erp -d client_secret=globex-erp-local-demo \
  | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p')
curl -H "Authorization: Bearer $TOKEN" http://localhost:18081/api/partner/invoices
```

Paste the token in [jwt.io](https://jwt.io) or decode it yourself: which claims tell the API who is calling?

## 2. What can go wrong?

Two new trust boundaries (internet → DMZ, DMZ → server zone), and the OWASP API Security Top 10 (2023) shows up in every row.

| STRIDE | Threat | OWASP API 2023 |
|---|---|---|
| I | A partner reads the invoices of another organisation by changing the id | API1 BOLA |
| T | A partner sends fields it should not set: `status`, `id`, `orgId` | API3 BOPLA (mass assignment) |
| D | One client floods the API, nobody else gets through | API4 Unrestricted resource consumption |
| E | A hidden admin endpoint answers to every valid token | API5 BFLA |
| E | A partner token works on the employee API, an employee token on the partner API | API5 BFLA |

## 3. What are we going to do about it? Your assignment

```bash
cd invoice-api
./mvnw test -Dtest='Step1*'
```

### Task 1 · I · BOLA → object-level check in every handler

> *On every request, the API shall verify that the caller owns the requested invoice.*

Version 0 fixed `InvoiceController`. The new `PartnerInvoiceController` was written by another team...

Test: `partnerCannotReadAnInvoiceOfAnotherOrganisation`.

### Task 2 · T · mass assignment → bind to a request record, not the entity

> *The API shall accept only the fields defined for each request and reject unknown fields.*

- `@RequestBody Invoice` lets the client set **every** field of the entity. Try `"status":"PAID"` or `"id": <an acme id>` as globex.
- Create request records (for example `CreateInvoiceRequest`, `UpdateInvoiceRequest`) with only the fields a client may set,
  and use them in `InvoiceController` and `PartnerInvoiceController`.
- Make Jackson reject unknown fields: `spring.jackson.deserialization.fail-on-unknown-properties=true`.
- Do you also want a **response** record? What does a partner see now that it should not (`createdBy`, `orgId`)?
- The Angular app sends the whole invoice on save. What happens to it now? Fix `invoice.service.ts` too.
- `checks/run.sh sast`: the Semgrep rule `request-body-bound-to-entity` should be gone.

Tests: `partnerCannotSetTheStatus`, `partnerCannotOverwriteAnInvoiceById`, `employeeCannotChangeTheOrganisation`, `employeeCannotSetTheStatusThroughAnUpdate`.

### Task 3 · E · hidden admin endpoint → method security on every endpoint

> *Every endpoint shall declare the authority it requires.*

- Log in as `alice`, copy her token from the browser's developer tools and call `/api/admin/invoices/export`.
- Enable method security (`@EnableMethodSecurity`) and put `@PreAuthorize` on every controller (class) or endpoint:
  `employee` for `/api/invoices`, `partner` for `/api/partner/invoices`, `admin` for `/api/admin`.
- `Step1ArchitectureTest` fails for every endpoint without `@PreAuthorize`. That is how a new endpoint
  that someone forgets stays closed: the build breaks.

Tests: `Step1ArchitectureTest`, `employeeCannotCallTheAdminExport`, `employeeCannotReadTheAuditTrail`,
`adminCanCallTheAdminExport`, `partnerCannotUseTheEmployeeApi`, `employeeCannotUseThePartnerApi`.

### Task 4 · D · no quota per client → rate limit at the gateway

> *The gateway shall limit each client per minute and answer 429 above the limit.*

- Look at `api-gateway/src/main/resources/application.yml`: the route has no filters, so no limit at all.
- Add the `RequestRateLimiter` filter (Redis token bucket), for example 5 requests per second with a burst of 10.
- Add a `KeyResolver` bean that limits **per client**: use the `azp` claim of the token (the client id), not the IP address.
  Why not the IP address?
- Check it against the running stack:

```bash
docker compose up -d --build --wait
checks/run.sh dast        # "D · burst of 60 requests is limited (HTTP 429 seen)"
```

## 4. Did we do a good job? Check

| Threat → control | Requirement | Check |
|---|---|---|
| I · BOLA → object-level check in every handler | Verify that the caller owns the invoice | Lab tests + DAST (globex ERP → acme invoice: 404) |
| T · mass assignment → request record | Accept only the defined fields, reject unknown fields | Lab tests + Semgrep `request-body-bound-to-entity` |
| D · no quota per client → rate limit at the gateway | Limit each client, answer 429 above the limit | DAST: burst of 60 requests expects 429 |
| E · hidden admin endpoint → method security | Every endpoint declares its authority | ArchUnit test in the PR build |

You are done when `./mvnw test`, `checks/run.sh sast` and `checks/run.sh dast` are green.

## Extra, if you are fast

- **Gateway or application?** List what the gateway does now (TLS, token signature, quota) and what only the app can do (ownership, fields).
  What happens if someone reaches the Invoice API directly on port 18080, without the gateway?
- **WAF:** where would a WAF go in this DFD? Which of today's threats would it stop, and which not?
- **API9 Improper inventory:** which endpoints of this API are public now? Should `/api/admin` be reachable through the gateway at all?
  Restrict the gateway route to `/api/partner/**`.
