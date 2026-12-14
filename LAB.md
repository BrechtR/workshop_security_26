# Lab, step 3: live notifications over WebSockets

> Slides: "Step 3: live notifications over WebSockets" up to "Step 3: from threat to check".
> This branch contains a solution of step 2. Its tests stay green.

## 1. Draw it: what is new

Colleagues see it live when an invoice is sent, and they comment on invoices in real time.
A **notification service** keeps a WebSocket open to every client, through the API gateway.

```
 Internet                         |  DMZ                    |  Server zone (datacenter)
                                  |                         |
 (SPA / mobile app) ---WSS--------+--> (API gateway) -------+--> (Notification service) · NEW
   long-lived connection          |    upgrades /ws         |         ^ event "invoice sent"
                                  |                         |   (Invoice API) ---SQL---> [Invoice DB]
```

| New in the code | What it does |
|---|---|
| `notification/WebSocketConfig` | WebSocket endpoint `/ws` with STOMP: subscribe to `/topic/org.{org}.invoices`, send to `/app/invoices.comment`. |
| `notification/StompAuthenticationInterceptor` | Checks the access token in the STOMP `CONNECT` frame. |
| `notification/CommentController` | A comment from one colleague goes to everybody of the organisation. |
| `NotificationService` | `InvoiceController.send` pushes a `SENT` event. |
| Gateway | New route `/ws/**`. |

In production the notification service is its own service. In the lab it is a package in the Invoice API,
so your laptop runs one JVM less.

Read `Step3WebSocketTest`: it connects a real STOMP client to a real server. That is the easiest way to see the protocol.

## 2. What can go wrong?

After the handshake, the same-origin policy and CORS no longer help. The connection stays open for hours.

| STRIDE | Threat | Where |
|---|---|---|
| S | An attacker's page opens a socket with the victim's credentials (cross-site WebSocket hijacking, CSWSH) | Client → notification |
| T | Messages from the client are trusted without validation | Gateway → notification |
| R | No record of who subscribed to which channel | Notification service |
| I | A user subscribes to another customer's topic | Notification service |
| D | Thousands of idle connections or huge messages exhaust the service | Gateway → notification |
| E | Authorization is checked at the handshake only, never per message | Notification service |

## 3. What are we going to do about it? Your assignment

```bash
cd invoice-api && ./mvnw test -Dtest='Step3*'
```

> The step 3 tests start a real server. If they fail on your laptop with
> "Unable to establish loopback connection", run them in Docker: `checks/run.sh tests-in-docker`.

### Task 1 · S · cross-site WebSocket hijacking → Origin allowlist (stop 1: the handshake)

> *A handshake from an origin not on the allowlist shall be rejected.*

- `WebSocketConfig` allows every origin. Browsers always send the `Origin` header on a WebSocket handshake,
  and CORS does not apply to WebSockets: the server must check it itself.
- Allow only the origins of our clients (`http://localhost:4200` in the lab).
- The gateway checks the Origin of a handshake too, but `api-gateway/.../application.yml` lets every origin through
  (`websocket.allowed-origin-patterns`). Set an allowlist there as well: defence in depth.
- Our clients send a token in the CONNECT frame, not a cookie. Is CSWSH still a risk then? When would it be critical?

Test: `handshakeFromAForeignOriginIsRejected`. DAST: "CSWSH: WebSocket handshake from a foreign origin" expects 403.

### Task 2 · I + R · another customer's topic → authorize and log every subscription (stop 2)

> *Each subscription shall be checked against the caller's tenant.*
> *The service shall log user, topic and time for every subscription.*

- Connect as bob and subscribe to `/topic/org.acme.invoices`. The CONNECT was authenticated. Was the SUBSCRIBE authorized?
- Write a `ChannelInterceptor` for `SUBSCRIBE` frames: the destination must be the topic of the caller's own organisation
  (the `org` claim of the token in `accessor.getUser()`). Refuse anything else, and log user and topic for every subscription.

Tests: `bobCannotSubscribeToTheTopicOfAcme`, `everySubscriptionIsLogged`.

### Task 3 · E · checked at the handshake only → check every SEND (stop 2)

> *Every SUBSCRIBE and SEND frame shall pass an authorization check.*

- `CommentController` takes any `invoiceId`. Bob can post "pay to this IBAN" on an acme invoice, and all acme colleagues see it.
- Check the invoice against the caller's organisation in every message handler, like the REST API does since version 0.
  In a `@MessageMapping` method you get the caller as a `Principal` parameter.

Tests: `bobCannotCommentOnAnInvoiceOfAcme`, `aliceCommentsOnHerOwnInvoice`.

### Task 4 · T + D · trusted messages, big messages → validate every message, set limits (stop 3)

> *Every incoming message shall be validated against its schema.*
> *The service shall limit message size and connections per user.*

- The client sends the `author` of a comment. Alice can post in the name of carol. Take the author from the token.
- Replace `CommentMessage` by a `CommentRequest` record with Bean Validation (`@NotNull`, `@NotBlank`, `@Size(max = 500)`)
  and `@Valid` on the parameter. Semgrep flags every `@MessageMapping` payload without `@Valid`.
- The limits in `WebSocketConfig` are 10 MB. A comment needs a few KB. Lower the message size limit and Tomcat's buffer (16 KB is plenty).

Tests: `theAuthorComesFromTheTokenNotFromTheMessage`, `invalidCommentsAreRejected`, `aBigMessageClosesTheSocket`.
Semgrep: `stomp-payload-without-valid`.

## 4. Did we do a good job? Check

| Threat → control | Requirement | Check |
|---|---|---|
| S · CSWSH → Origin allowlist | Reject a handshake from a foreign origin | Lab test + DAST (403) |
| I · another customer's topic → authorize every subscription | Check each subscription against the caller's tenant | Lab test |
| R · no record → log every subscription | Log user, topic and time | Lab test |
| E · handshake only → check every SEND | Every frame passes an authorization check | Lab test |
| T · trusted messages → validate every message | Validate against the schema | Lab test + Semgrep |
| D · big messages → limits | Limit message size | Lab test |

You are done when `./mvnw test`, `checks/run.sh sast` and `checks/run.sh dast` are green.

## Extra, if you are fast

- **D · connections per user:** limit the number of open sessions per user (count them on `SessionConnectEvent` and
  `SessionDisconnectEvent`) and close idle sessions with STOMP heartbeats. Why does the gateway's rate limit not help here?
- **E · revoked access:** the token was valid at CONNECT. An hour later the user's role was removed, or the token expired.
  The socket is still open. What do you do? (Check the expiry on every frame, or close sessions when the token expires.)
- **Spring Security for messaging:** `@EnableWebSocketSecurity` gives you `AuthorizationManager` rules per destination,
  like `authorizeHttpRequests` for HTTP. Rewrite your interceptor with it.
