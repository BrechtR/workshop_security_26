# Lab, step 5: OAuth/OIDC and mTLS between services

> Slides: "Step 5: OAuth/OIDC and mTLS between services" up to "Step 5: from threat to check".
> This branch contains a solution of step 4. Its tests stay green.

## 1. Draw it: what is new

More services call each other inside the datacenter. A token proves who the **user** is; it does not prove
which **service** is calling, or for which service the token was meant.

```
 DMZ                            |  Server zone
                                |
 (API gateway) --HTTP-----------+--> (Invoice API) :18080   partner and mobile calls, today plain HTTP
               ..mTLS (to do)...+..> (Invoice API) :18443   internal TLS port, NEW
                                |
 (Reporting service) --token----+--> (Reporting API)        NEW in the realm: its tokens are for the reporting API
```

| New in the code | What it does |
|---|---|
| `certs/generate.sh` | A small internal CA and a certificate per service (`CN=invoice-api`, `CN=api-gateway`), valid 30 days. Docker compose runs it for you (service `certs`). Locally: run it once. |
| `InternalTlsConfig` | A second port on the API, **18443**, HTTPS with the internal CA. A caller *may* show a client certificate (client-auth "want"). |
| Keycloak client `reporting-service` | A new internal service with a client credentials token (secret `reporting-local-demo`). |

The gateway still calls the API on `http://invoice-api:18080`. Nothing uses port 18443 yet.

## 2. What can go wrong?

| STRIDE | Threat | Where |
|---|---|---|
| S | A fake or compromised service calls the API directly, around the gateway | Server zone |
| T | Plaintext traffic between the services is read or changed | Gateway → API |
| R | The API cannot tell which service called | Invoice API |
| I | Internal flows unencrypted | All internal flows |
| E | A token for service A is replayed against service B (the "confused deputy") | Every resource server |
| D | An expired certificate takes everything down | All services |

## 3. What are we going to do about it? Your assignment

```bash
checks/run.sh tests-in-docker          # or: cd invoice-api && ./mvnw test -Dtest='Step5*'
```

### Task 1 · E · a replayed token → audience check (stop 1)

> *The API shall reject a token issued for another audience.*

- Get a token for `reporting-service` (see `checks/dast.sh`, step 5) and call `GET /api/invoices` with it. Why does it work?
  Same realm, same signature, same issuer: the API never asks *for whom* the token was issued.
- Let the API check the `aud` claim. Spring Boot has a property for it.
- Keycloak must then put `invoice-api` in the `aud` of every token that is meant for us: an **audience mapper**
  (`oidc-audience-mapper`, `included.custom.audience`) on the clients that call the invoice API. Which clients? Not `reporting-service`.

Tests: `aTokenForAnotherServiceIsRejected`, `aTokenWithoutAudienceIsRejected`.
DAST: "a token of the reporting service on the invoice API" expects 401.

### Task 2 · S · around the gateway → only the gateway's certificate (stop 2)

> *Calls from outside (partners and the mobile app) shall only be accepted from the API gateway, proven by its client certificate.*

- Partners and the mobile app must come through the gateway: that is where the token check and the quotas of
  steps 1 and 2 live. Today a partner or app token works on the API directly too, without any quota.
- For `/api/partner/**` and `/api/mobile/**`, require a client certificate with `CN=api-gateway`. Tomcat has checked
  the chain already (only our CA is trusted); the certificate is in the request attribute
  `jakarta.servlet.request.X509Certificate`. A servlet filter, or Spring Security's `x509()`, will do.
- Employees (the web app, behind nginx) keep working without a certificate: in the DFD of version 0 they are on the
  internal network and talk to the API directly. That is a design choice; write it down in the threat model.

Tests: `partnerCallWithoutClientCertificateIsRejected`, `partnerCallWithTheCertificateOfAnotherServiceIsRejected`,
`partnerCallThroughTheGatewayIsAccepted`, `mobileCallWithoutClientCertificateIsRejected`, `employeesNeedNoClientCertificate`.
DAST: "partner call straight to the API" and "mobile call straight to the API" expect 403.

Through the running gateway, task 2 only works together with task 3: once the API wants the gateway's certificate,
the gateway must show it (mTLS on 18443). The lab tests of task 2 work on their own. Doing task 3 first is fine too.

### Task 3 · T · plaintext → the gateway calls the API over mTLS (stop 2)

> *No plaintext ports between services.*

- Point the gateway's route to `https://invoice-api:18443` (locally `https://localhost:18443`).
- Give the gateway its own certificate (`api-gateway.p12`) and the trust store as an **SSL bundle**
  (`spring.ssl.bundle.jks.*`), and let the gateway's HTTP client use it:
  `spring.cloud.gateway.server.webflux.httpclient.ssl.ssl-bundle`.
- The gateway now checks the API's certificate too: mutual TLS.

DAST: "acme ERP reads its own invoice" through the gateway (step 1) must stay green after task 2.

### Task 4 · R · which service called? → log the caller from the certificate (stop 2)

> *The API shall log the calling service, from its certificate, for every partner call.*

- In the same place as task 2: log the CN of the certificate and the path, with parameters.

Test: `theCallingServiceIsLogged`. DAST: "the API logs the calling service (api-gateway) for partner calls".

## 4. Did we do a good job? Check

| Threat → control | Requirement | Check |
|---|---|---|
| E · replayed token → audience check | Reject a token for another audience | Lab tests + DAST (401) |
| S · fake service → mTLS, a certificate per service | Partner calls only from the gateway | Lab tests + DAST (403) |
| T · plaintext → no plaintext ports | The gateway calls the API over TLS | DAST (partner call through the gateway) |
| R · no caller identity → log the caller | Log the calling service | Lab test + DAST |
| I · internal flows → encrypt every internal flow | TLS on every flow | Extra |
| D · expired certificate → rotation | Short-lived, automated | Extra |

You are done when `./mvnw test` (or `checks/run.sh tests-in-docker`) and `checks/run.sh dast` are green.

## Extra, if you are fast

- **D · rotation:** the certificates live 30 days. `FORCE=1 certs/generate.sh` and restart: what breaks, and how would
  you rotate without downtime (two CAs in the trust store for a while)? In Kubernetes, cert-manager or a service mesh
  does this for you.
- **I · every internal flow:** PostgreSQL and Redis are still plain. Turn on TLS for the JDBC URL (`sslmode=verify-full`).
- **E · token exchange:** the reporting service needs invoice data. Instead of a token for everything, it asks Keycloak
  for a token *for the invoice API*, with only the scope it needs (OAuth 2.0 Token Exchange, RFC 8693).
