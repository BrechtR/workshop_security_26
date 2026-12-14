#!/usr/bin/env bash
# Black-box checks against the running stack ("Deploy to test + DAST").
# Tokens come from Keycloak via the test-only client "dast-runner".
set -uo pipefail

KEYCLOAK=${KEYCLOAK:-http://localhost:18180}
API=${API:-http://localhost:18080}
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

exit $FAILED
