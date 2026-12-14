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

exit $FAILED
