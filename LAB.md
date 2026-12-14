# Lab, step 2: a mobile app for customers

> Slides: "Step 2: a mobile app for customers" up to "Step 2: from threat to check".
> This branch contains a solution of step 1. Its tests stay green.

## 1. Draw it: what is new

Our customers' employees get a **mobile app**. It calls the API through the API gateway,
with a token of the new Keycloak client `invoice-mobile`.
The big change in the picture: **our code now runs on the attacker's device.**

```
 Internet                                   |  DMZ                 |  Server zone (datacenter)
                                            |                      |
 [Partner ERP] ---client cred.--------------+--> (API gateway) ----+--> (Invoice API) ---SQL---> [Invoice DB]
 (Mobile app) · NEW --HTTPS + user token----+-->   + Redis quota   |
   on the customer's phone:                 |                      |
   config, tokens, cached invoices          |                      |
```

| New in the code | What it does |
|---|---|
| `mobile/` | The part of the Android app that matters here: config, network rules, login, API calls. Not buildable, see `mobile/README.md`. |
| `MobileInvoiceController` | `GET /api/mobile/invoices` (open invoices) and `POST /api/mobile/invoices/{id}/mark-paid` (administrators only). |
| Keycloak | Client `invoice-mobile`. |

Put yourself in the attacker's seat: you downloaded the APK and unpacked it. Open every file in `mobile/`.
What do you learn? What can you do with it, without the app?

## 2. What can go wrong?

| STRIDE | Threat | Where |
|---|---|---|
| S | A repackaged app calls our API as if it were the real one | Mobile app → gateway |
| T | Traffic is intercepted with a proxy and a user-installed CA | Mobile app → gateway |
| R | A user denies an action made on a shared or stolen phone | Mobile app |
| I | A client secret is extracted from the app binary | Mobile app |
| I | Invoices and tokens are stored unencrypted on the device | Mobile app |
| D | A modified app hammers the API at full speed | Mobile app → gateway |
| E | The app (and the API) trust a role flag stored on the device | Mobile app → API |

The OWASP **MASVS** (Mobile Application Security Verification Standard) is the requirements list,
the **MASTG** (testing guide) tells you how to test each requirement.

## 3. What are we going to do about it? Your assignment

```bash
cd invoice-api && ./mvnw test -Dtest='Step2*'        # Windows: mvnw.cmd test -Dtest=Step2*
cd api-gateway && ./mvnw test -Dtest='Step2*'
checks/run.sh sast                                   # the static scan of the app: 7 findings now
```

### Task 1 · I · secret in the app → a public client with PKCE (stop 1: nothing to steal)

> *The app shall contain no secret that grants API access on its own.*

- Get a token with the secret from `config.json`, without the app:
  ```bash
  curl -s -X POST http://localhost:18180/realms/invoices/protocol/openid-connect/token \
    -d grant_type=password -d client_id=invoice-mobile -d client_secret=mobile-local-demo-secret \
    -d username=alice -d password=alice
  ```
- A secret in an app is not a secret. Make `invoice-mobile` a **public client** in `keycloak/realm-invoices.json`:
  no secret, no password grant (`directAccessGrantsEnabled`), authorization code flow with **PKCE** (`pkce.code.challenge.method: S256`).
  Compare with the `invoice-web` client: same situation, same answer.
- Fix the app: no `clientSecret` in `config.json`, and `AuthClient.kt` logs in through the system browser with code + PKCE
  (on Android: the AppAuth library). Why the system browser and not our own login screen?
- Restart Keycloak with a clean realm: `docker compose up -d --force-recreate keycloak`.

Checks: Semgrep `mobile-client-secret-in-app`, `mobile-password-grant`; DAST "the client secret from the app gives no token", "the mobile client requires PKCE".

### Task 2 · T · interception with a user CA → TLS only (stop 2: protect the link)

> *The app shall refuse a connection with an untrusted certificate.*

- Read `network_security_config.xml` and `AndroidManifest.xml`. Which proxy can read the traffic of the release build?
- Allow no cleartext traffic, and trust user-installed certificates **only in debug builds** (`<debug-overrides>`).
- Certificate pinning: would you add it? What does it cost when the certificate of the gateway changes? (Slide "Secure storage and certificate pinning".)

Checks: Semgrep `mobile-cleartext-traffic`, `mobile-trusts-user-certificates`. In a real project: the MASTG test with a proxy and a user CA must fail.

### Task 3 · E · role flag on the device → roles from the token only (stop 3: trust only the server)

> *The API shall take roles from the token, never from app data.*

- `MobileInvoiceController.markPaid` trusts the `X-App-Role` header that the app sends. Try it as alice
  (a token via the test-only client `dast-runner`):
  ```bash
  ALICE=$(curl -s -X POST http://localhost:18180/realms/invoices/protocol/openid-connect/token \
    -d grant_type=password -d client_id=dast-runner -d username=alice -d password=alice \
    | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p')
  curl -X POST -H "Authorization: Bearer $ALICE" -H "X-App-Role: admin" http://localhost:18081/api/mobile/invoices/2/mark-paid
  ```
- Take the role from the token: `@PreAuthorize("hasRole('ADMIN')")`, and drop the header in the API and in `InvoiceApi.kt`.
- The app may still hide the button for employees. That is user experience, not security.

Tests: `roleHeaderFromTheAppIsIgnored`, `adminFromTheTokenMarksAnInvoicePaid`. Semgrep: `mobile-role-header-from-app`.

### Task 4 · D · a modified app floods the API → a quota per user (stop 3)

> *The gateway shall answer 429 when one user of the app exceeds its quota, without blocking the other users.*

- Step 1 limits per client: the `azp` claim. What is the `azp` of every token the mobile app gets?
  What happens to all other users when one user runs a modified app in a loop?
- Change the `KeyResolver` in `api-gateway` so a public client gets a bucket **per user** (`azp` + `sub`),
  and a partner ERP still gets one bucket per client.

Test: `Step2RateLimitTest` in `api-gateway`. DAST: "bob still gets through while alice floods the API with the same app".

## 4. Did we do a good job? Check

| Threat → control | Requirement | Check |
|---|---|---|
| I · secret in the app → public client, PKCE | No secret in the app grants API access | Semgrep (static scan of the app) + DAST against Keycloak |
| T · interception → TLS only | Refuse untrusted certificates | Semgrep on the network security config; MASTG test before release |
| E · role flag on the device → roles from the token | Roles come from the token only | Lab tests + DAST (header ignored: 403) |
| D · modified app floods → quota per user | 429 for one user, the others get through | Gateway test + DAST |

You are done when the tests of `invoice-api` and `api-gateway`, `checks/run.sh sast` and `checks/run.sh dast` are green.

## Extra, if you are fast

- **R · who did it?** Log the device too: let the app send a device id (`X-Device-Id`, an id the app generates at install)
  and store it with the `INVOICE_PAID` audit entry (a Flyway migration `V3__...` for the new column).
  Can the user lie about the device id? Is it still useful?
- **I · the cache on the phone:** `Session.kt` stores the token in `SharedPreferences`. On a rooted phone, or in a backup
  (`android:allowBackup="true"`), it is readable. Where should tokens go? (Android Keystore, iOS Keychain; MASVS-STORAGE.)
- **S · the repackaged app:** with no secret in the app, how does the API know it is talking to *our* app? Does it need to?
  (Look up app attestation: Play Integrity, App Attest. What do they prove, and what not?)
