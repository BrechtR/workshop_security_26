#!/usr/bin/env sh
# Step 5: a small internal CA and a certificate per service, for mTLS between the services.
#   certs/generate.sh            writes certs/out (not in git); docker compose runs it for you
#   FORCE=1 certs/generate.sh    new certificates (rotation)
# Needs keytool (comes with every JDK). The certificates are valid for 30 days: short-lived on purpose.
set -eu
OUT="${1:-$(dirname "$0")/out}"
PW="${CERT_PASSWORD:-changeit}"   # protects the local keystores only; a real platform uses a secrets manager
DAYS=30
mkdir -p "$OUT"
cd "$OUT"
if [ -f truststore.p12 ] && [ "${FORCE:-0}" != "1" ]; then
  echo "Certificates exist in $OUT (FORCE=1 to make new ones)"
  exit 0
fi
rm -f ./*.p12 ./*.pem ./*.csr

kt() { keytool "$@" 2>&1 | grep -v "^Warning\|^The JKS\|^$\|keystore is\|Certificate was added" || true; }

# The internal CA: signs the service certificates. Its private key stays in ca.p12.
kt -genkeypair -alias ca -keyalg EC -groupname secp256r1 -dname "CN=Craftcode internal CA" -ext bc:c \
  -validity $DAYS -keystore ca.p12 -storetype PKCS12 -storepass "$PW"
kt -exportcert -rfc -alias ca -keystore ca.p12 -storepass "$PW" -file ca.pem
# What every service trusts: certificates signed by our CA, nothing else.
kt -importcert -noprompt -alias ca -file ca.pem -keystore truststore.p12 -storetype PKCS12 -storepass "$PW"

# One certificate per service: its identity is the CN.
for svc in invoice-api api-gateway; do
  kt -genkeypair -alias "$svc" -keyalg EC -groupname secp256r1 -dname "CN=$svc" -validity $DAYS \
    -keystore "$svc.p12" -storetype PKCS12 -storepass "$PW"
  kt -certreq -alias "$svc" -keystore "$svc.p12" -storepass "$PW" -file "$svc.csr"
  kt -gencert -alias ca -keystore ca.p12 -storepass "$PW" -infile "$svc.csr" -outfile "$svc.pem" -rfc \
    -validity $DAYS -ext "SAN=dns:$svc,dns:localhost" -ext "EKU=serverAuth,clientAuth"
  kt -importcert -noprompt -alias ca -file ca.pem -keystore "$svc.p12" -storepass "$PW"
  kt -importcert -noprompt -alias "$svc" -file "$svc.pem" -keystore "$svc.p12" -storepass "$PW"
  rm -f "$svc.csr"
done
chmod a+r ./*.p12 ./*.pem
echo "Certificates written to $OUT, valid for $DAYS days"
