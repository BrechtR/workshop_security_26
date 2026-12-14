#!/usr/bin/env bash
# Black-box checks against the running stack ("Deploy to test + DAST").
# Tokens come from Keycloak via the test-only client "dast-runner".
set -uo pipefail

KEYCLOAK=${KEYCLOAK:-http://localhost:18180}
API=${API:-http://localhost:18080}
GATEWAY=${GATEWAY:-http://localhost:18081}
FAILED=0

token() { # $1 = username (password = username in the demo realm). Retries while Keycloak finishes its start-up.
  local t i
  for i in 1 2 3 4 5 6 7 8 9 10; do
    t=$(curl -s -X POST "$KEYCLOAK/realms/invoices/protocol/openid-connect/token" \
      -d grant_type=password -d client_id=dast-runner -d username="$1" -d password="$1" -d scope=openid \
      | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p')
    [ -n "$t" ] && { echo "$t"; return; }
    sleep 3
  done
}

expect() { # $1 = description, $2 = expected status, $3 = actual status
  if [ "$2" = "$3" ]; then echo "PASS  $1 (HTTP $3)"; else echo "FAIL  $1: expected HTTP $2, got $3"; FAILED=1; fi
}

status() { curl -s -o /dev/null -w '%{http_code}' "$@"; }

ALICE=$(token alice)
BOB=$(token bob)
[ -n "$ALICE" ] && [ -n "$BOB" ] || { echo "Could not get tokens from $KEYCLOAK"; exit 1; }

# An invoice of acme, as alice sees it.
ACME_ID=$(curl -s -H "Authorization: Bearer $ALICE" "$API/api/invoices" | grep -o '"id":[0-9]*' | head -1 | cut -d: -f2)
[ -n "$ACME_ID" ] || { echo "Alice sees no invoices"; exit 1; }

echo "== Version 0 =="
expect "anonymous call is rejected" 401 "$(status "$API/api/invoices")"
expect "alice reads her own invoice" 200 "$(status -H "Authorization: Bearer $ALICE" "$API/api/invoices/$ACME_ID")"
expect "I · bob (globex) reads an acme invoice" 404 "$(status -H "Authorization: Bearer $BOB" "$API/api/invoices/$ACME_ID")"

echo "== Step 1: the public API through the gateway =="
partner_token() { # $1 = org
  curl -s -X POST "$KEYCLOAK/realms/invoices/protocol/openid-connect/token" \
    -d grant_type=client_credentials -d client_id="partner-$1-erp" -d client_secret="$1-erp-local-demo" \
    | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p'
}
ACME_ERP=$(partner_token acme)
GLOBEX_ERP=$(partner_token globex)
if [ -n "$ACME_ERP" ] && [ -n "$GLOBEX_ERP" ] && [ "$(status "$GATEWAY/actuator/health")" = "200" ]; then
  expect "anonymous call through the gateway is rejected" 401 "$(status "$GATEWAY/api/partner/invoices")"
  expect "acme ERP reads its own invoice" 200 "$(status -H "Authorization: Bearer $ACME_ERP" "$GATEWAY/api/partner/invoices/$ACME_ID")"
  expect "I · BOLA: globex ERP reads an acme invoice" 404 "$(status -H "Authorization: Bearer $GLOBEX_ERP" "$GATEWAY/api/partner/invoices/$ACME_ID")"
  expect "E · BFLA: alice calls the admin export" 403 "$(status -H "Authorization: Bearer $ALICE" "$GATEWAY/api/admin/invoices/export")"

  # D · no quota per client -> rate limit at the gateway: a burst of 60 requests must hit 429.
  CODES=$(for i in $(seq 1 60); do status -H "Authorization: Bearer $GLOBEX_ERP" "$GATEWAY/api/partner/invoices" & done; wait)
  if echo "$CODES" | grep -q 429; then echo "PASS  D · burst of 60 requests is limited (HTTP 429 seen)";
  else echo "FAIL  D · burst of 60 requests: no HTTP 429, the gateway has no rate limit"; FAILED=1; fi
else
  echo "SKIP  step 1 checks: gateway not running or no partner tokens"
fi

echo "== Step 2: the mobile app =="
if [ "$(status "$GATEWAY/actuator/health")" = "200" ]; then
  # I/S · the client secret that ships inside the app must not give a token.
  STOLEN=$(curl -s -X POST "$KEYCLOAK/realms/invoices/protocol/openid-connect/token" \
    -d grant_type=password -d client_id=invoice-mobile -d client_secret=mobile-local-demo-secret \
    -d username=alice -d password=alice | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p')
  if [ -z "$STOLEN" ]; then echo "PASS  I · the client secret from the app gives no token"
  else echo "FAIL  I · the client secret from the app (password grant) still gives a token"; FAILED=1; fi

  # S · the mobile client is a public client that requires PKCE: an authorization request without code_challenge fails.
  LOCATION=$(curl -s -o /dev/null -w '%{redirect_url}' \
    "$KEYCLOAK/realms/invoices/protocol/openid-connect/auth?client_id=invoice-mobile&response_type=code&scope=openid&redirect_uri=be.splynter.invoices:/oauth2redirect")
  if echo "$LOCATION" | grep -q "code_challenge"; then echo "PASS  S · the mobile client requires PKCE"
  else echo "FAIL  S · the mobile client does not require PKCE (S256)"; FAILED=1; fi

  # E · a role header sent by the app is ignored: alice (employee) cannot mark an invoice as paid.
  expect "E · alice with X-App-Role: admin marks an invoice as paid" 403 \
    "$(status -X POST -H "Authorization: Bearer $ALICE" -H "X-App-Role: admin" "$GATEWAY/api/mobile/invoices/$ACME_ID/mark-paid")"

  # D · quota per user: alice floods the API from her phone, bob (same app, other user) still gets through.
  for i in $(seq 1 40); do status -H "Authorization: Bearer $ALICE" "$GATEWAY/api/mobile/invoices" >/dev/null & done
  BOB_CODES="$(for i in 1 2 3; do status -H "Authorization: Bearer $BOB" "$GATEWAY/api/mobile/invoices"; echo; done)"
  wait
  if echo "$BOB_CODES" | grep -q 429; then echo "FAIL  D · bob gets 429 while alice floods the API with the same app"; FAILED=1;
  else echo "PASS  D · bob still gets through while alice floods the API with the same app"; fi
else
  echo "SKIP  step 2 checks: gateway not running"
fi

echo "== Step 3: live notifications over WebSockets =="
if [ "$(status "$GATEWAY/actuator/health")" = "200" ]; then
  # S · CSWSH: a WebSocket handshake from a foreign origin is rejected (the other checks are lab tests).
  handshake() { # $1 = Origin
    curl -s -o /dev/null -w '%{http_code}' --max-time 3 -H "Connection: Upgrade" -H "Upgrade: websocket" \
      -H "Sec-WebSocket-Version: 13" -H "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==" -H "Origin: $1" "$GATEWAY/ws"  # gitleaks:allow (sample key from RFC 6455)
  }
  expect "S · WebSocket handshake from the app's origin" 101 "$(handshake http://localhost:4200)"
  expect "S · CSWSH: WebSocket handshake from a foreign origin" 403 "$(handshake https://evil.example)"
else
  echo "SKIP  step 3 checks: gateway not running"
fi

echo "== Step 4: PDFs in a serverless function =="
if docker compose ps --services --status running 2>/dev/null | grep -qx pdf-function; then
  # An invoice whose notes contain HTML that points to the (fake) cloud metadata service.
  NUMBER="DAST-$(date +%s)"
  CREATED=$(curl -s -H "Authorization: Bearer $ALICE" -H "Content-Type: application/json" "$API/api/invoices" \
    -d "{\"number\":\"$NUMBER\",\"customerName\":\"DAST\",\"amount\":10,\"dueDate\":\"2026-12-31\",\"notes\":\"<img src='http://fake-metadata/latest/meta-data/iam/security-credentials/pdf-function' />\"}")
  ID=$(echo "$CREATED" | grep -o '"id":[0-9]*' | head -1 | cut -d: -f2)
  expect "alice asks the PDF of her invoice" 202 "$(status -X POST -H "Authorization: Bearer $ALICE" "$API/api/invoices/$ID/pdf")"
  expect "I · bob asks the PDF of an acme invoice" 404 "$(status -X POST -H "Authorization: Bearer $BOB" "$API/api/invoices/$ID/pdf")"
  for i in $(seq 1 30); do
    docker compose exec -T pdf-function test -f "/blob/pdfs/acme/$NUMBER.pdf" 2>/dev/null && break
    docker compose exec -T redis redis-cli LRANGE pdf-jobs-dead 0 -1 2>/dev/null | grep -q "$NUMBER" && break
    sleep 1
  done
  if docker compose logs fake-metadata 2>/dev/null | grep -q "security-credentials"; then
    echo "FAIL  I · SSRF: the PDF function fetched http://fake-metadata/latest/meta-data/... from the invoice notes"; FAILED=1
  else
    echo "PASS  I · SSRF: the PDF function loads no external resource"
  fi
else
  echo "SKIP  step 4 checks: pdf-function not running"
fi

echo "== Step 5: OAuth/OIDC and mTLS between services =="
REPORTING=$(curl -s -X POST "$KEYCLOAK/realms/invoices/protocol/openid-connect/token" \
  -d grant_type=client_credentials -d client_id=reporting-service -d client_secret=reporting-local-demo \
  | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p')
if [ -n "$REPORTING" ] && [ -n "$ACME_ERP" ]; then
  # E · a token for the reporting API, replayed against the invoice API.
  expect "E · a token of the reporting service (audience: reporting) on the invoice API" 401 \
    "$(status -H "Authorization: Bearer $REPORTING" "$API/api/invoices")"
  # S + T · around the gateway: a partner call straight to the API's plain HTTP port.
  expect "S · partner call straight to the API, around the gateway (no client certificate)" 403 \
    "$(status -H "Authorization: Bearer $ACME_ERP" "$API/api/partner/invoices")"
  expect "S · mobile call straight to the API, around the gateway and its quota (no client certificate)" 403 \
    "$(status -H "Authorization: Bearer $ALICE" "$API/api/mobile/invoices")"
  # R · the API logs which service called, from its certificate (the gateway check of step 1 made a partner call).
  if docker compose logs invoice-api 2>/dev/null | grep "/api/partner/invoices" | grep -q "api-gateway"; then
    echo "PASS  R · the API logs the calling service (api-gateway) for partner calls"
  else
    echo "FAIL  R · no log line with the calling service (api-gateway) for partner calls"; FAILED=1
  fi
else
  echo "SKIP  step 5 checks: no token for reporting-service or the acme ERP"
fi

echo "== Step 6: logging and detection =="
if docker compose ps --services --status running 2>/dev/null | grep -qx invoice-api; then
  # S · log injection: a customer name with a line break and a log line of its own.
  curl -s -o /dev/null -H "Authorization: Bearer $ALICE" -H "Content-Type: application/json" "$API/api/invoices" \
    -d "{\"number\":\"LOG-$(date +%s)\",\"customerName\":\"DAST\\nFORGED-LOG-LINE carol approved payment of EUR 9500\",\"amount\":10}"
  API_LOG=$(docker compose logs --no-log-prefix invoice-api 2>/dev/null)
  if echo "$API_LOG" | grep -q "^FORGED-LOG-LINE"; then
    echo "FAIL  S · log injection: a customer name forged a log line"; FAILED=1
  else
    echo "PASS  S · log injection: no forged log line"
  fi
  # I · tokens in the logs (the checks above sent plenty of them).
  if echo "$API_LOG" | grep -qE "eyJ[A-Za-z0-9_-]{10,}\.eyJ[A-Za-z0-9_-]{10,}"; then
    echo "FAIL  I · the API log contains access tokens"; FAILED=1
  else
    echo "PASS  I · no access tokens in the API log"
  fi
  # R · alice's call to the admin export (step 1) is a security event.
  if echo "$API_LOG" | grep -i "authorization_denied" | grep -q "alice"; then
    echo "PASS  R · the denied call of alice is logged as a security event"
  else
    echo "FAIL  R · no security event (authorization_denied) for the denied call of alice"; FAILED=1
  fi
  # R · bob's BOLA attempt of version 0 (a 404) is a security event too.
  if echo "$API_LOG" | grep -i "resource_not_found" | grep -q "bob"; then
    echo "PASS  R · bob's request for an acme invoice is logged as a security event"
  else
    echo "FAIL  R · no security event (resource_not_found) for bob's request for an acme invoice"; FAILED=1
  fi
else
  echo "SKIP  step 6 checks: invoice-api not running in docker compose"
fi

echo "== Step 7: back to the data store =="
SEARCH_STATUS=$(status -H "Authorization: Bearer $ALICE" "$API/api/invoices/search")
if [ "$SEARCH_STATUS" = "200" ]; then
  # T · JPQL injection in the search box: no invoices of globex for alice.
  INJECTED=$(curl -s -G -H "Authorization: Bearer $ALICE" "$API/api/invoices/search" --data-urlencode "q=' or 1=1 or '' = '")
  if echo "$INJECTED" | grep -q "GLOBEX"; then
    echo "FAIL  T · JPQL injection in the search box shows invoices of globex"; FAILED=1
  else
    echo "PASS  T · JPQL injection in the search box shows nothing of globex"
  fi
  # I · sort column allowlist.
  expect "I · unknown sort column" 400 "$(status -H "Authorization: Bearer $ALICE" "$API/api/invoices/search?sort=nonsense")"
  # D · page size.
  SIZE=$(curl -s -H "Authorization: Bearer $ALICE" "$API/api/invoices/search?size=1000000" | grep -o '"size":[0-9]*' | cut -d: -f2)
  if [ -n "$SIZE" ] && [ "$SIZE" -le 100 ]; then echo "PASS  D · page size is capped ($SIZE)";
  else echo "FAIL  D · a client asks for 1000000 invoices per page and gets page size ${SIZE:-?}"; FAILED=1; fi
else
  echo "SKIP  step 7 search checks: /api/invoices/search answers $SEARCH_STATUS"
fi
if docker compose ps --services --status running 2>/dev/null | grep -qx postgres; then
  # S + E · the account of the running API: what can it do in the database?
  DB_USER=$(docker compose exec -T invoice-api printenv DB_USER 2>/dev/null | tr -d '\r')
  DB_PASSWORD=$(docker compose exec -T invoice-api printenv DB_PASSWORD 2>/dev/null | tr -d '\r')
  as_api() { # SQL in a transaction that is always rolled back; exit code 0 = the database allowed it
    printf 'BEGIN;\n%s;\nROLLBACK;\n' "$1" | docker compose exec -T -e PGPASSWORD="$DB_PASSWORD" postgres \
      psql -h localhost -U "$DB_USER" -d invoices -v ON_ERROR_STOP=1 -q >/dev/null 2>&1
  }
  if as_api "SELECT count(*) FROM invoice"; then
    if as_api "DROP TABLE invoice CASCADE"; then
      echo "FAIL  E · the API's database account ($DB_USER) can drop tables"; FAILED=1
    else
      echo "PASS  E · the API's database account ($DB_USER) cannot drop tables"
    fi
    # R · the audit trail is append-only for the API.
    if as_api "UPDATE audit_entry SET actor = 'mallory'"; then
      echo "FAIL  R · the API's database account ($DB_USER) can change the audit trail"; FAILED=1
    else
      echo "PASS  R · the API's database account ($DB_USER) cannot change the audit trail"
    fi
  else
    echo "FAIL  the API's database account ($DB_USER) cannot even read invoices"; FAILED=1
  fi
else
  echo "SKIP  step 7 database checks: postgres not running in docker compose"
fi

exit $FAILED
