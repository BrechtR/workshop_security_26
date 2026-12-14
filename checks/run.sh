#!/usr/bin/env bash
# Run the pipeline checks locally. Usage: checks/run.sh secrets|sca|sast|iac|tests|tests-in-docker|dast|all
set -uo pipefail
cd "$(dirname "$0")/.."
ROOT="$(pwd)"
# Git Bash on Windows: stop MSYS from rewriting the /src paths for docker.
export MSYS_NO_PATHCONV=1

GITLEAKS_IMAGE=ghcr.io/gitleaks/gitleaks:v8.30.1
TRIVY_IMAGE=aquasec/trivy:0.77.0
SEMGREP_IMAGE=semgrep/semgrep:1.189.0

# Maven wrapper: mvnw.cmd in Git Bash on Windows, mvnw elsewhere.
mvnw() {
  case "$OSTYPE" in
    msys*|cygwin*) ./mvnw.cmd "$@" ;;
    *) ./mvnw "$@" ;;
  esac
}

secrets() {
  echo "== Secret scan (gitleaks) =="
  docker run --rm -v "$ROOT:/src" "$GITLEAKS_IMAGE" git /src --redact --no-banner
}

sca() {
  echo "== SCA + SBOM: CycloneDX SBOM per Java component, Trivy fails on CRITICAL =="
  # We scan the SBOM, not the pom: Trivy then needs no Maven Central lookups (which rate-limit a classroom).
  local rc=0
  for m in invoice-api api-gateway pdf-function; do
    [ -f "$m/pom.xml" ] || continue
    (cd "$m" && mvnw -B -ntp -q org.cyclonedx:cyclonedx-maven-plugin:makeAggregateBom) || return 1
    echo "-- $m/target/bom.json"
    docker run --rm -v "$ROOT:/src" -v trivy-cache:/root/.cache "$TRIVY_IMAGE" sbom \
      --severity CRITICAL --exit-code 1 "/src/$m/target/bom.json" || rc=1
  done
  echo "-- invoice-web/package-lock.json"
  docker run --rm -v "$ROOT:/src" -v trivy-cache:/root/.cache "$TRIVY_IMAGE" fs \
    --scanners vuln --severity CRITICAL --exit-code 1 --skip-dirs /src/invoice-web/node_modules /src/invoice-web || rc=1
  return $rc
}

sast() {
  echo "== SAST (semgrep, our own rules) =="
  docker run --rm -v "$ROOT:/src" -w /src "$SEMGREP_IMAGE" \
    semgrep scan --config semgrep --error --metrics off --exclude node_modules .
}

iac() {
  echo "== IaC scan (semgrep, our own rules for infra/ and observability/) =="
  local dirs
  dirs=$(ls -d infra observability 2>/dev/null)
  [ -n "$dirs" ] || { echo "no infra/ yet (from step 4)"; return 0; }
  # shellcheck disable=SC2086
  docker run --rm -v "$ROOT:/src" -w /src "$SEMGREP_IMAGE" \
    semgrep scan --config checks/iac-rules --error --metrics off $dirs
}

tests() {
  echo "== Tests (including the lab tests) =="
  local rc=0
  for m in invoice-api api-gateway pdf-function; do
    [ -d "$m/src/test" ] || continue
    echo "-- $m"
    (cd "$m" && mvnw -B -ntp test) || rc=1
  done
  return $rc
}

# The same tests in a Linux container: for laptops where tests with a real server
# (WebSockets, from step 3) cannot open a local socket. Only Docker needed, no JDK.
tests_in_docker() {
  echo "== Tests in Docker (eclipse-temurin:21-jdk) =="
  local rc=0
  for m in invoice-api api-gateway pdf-function; do
    [ -d "$m/src/test" ] || continue
    echo "-- $m"
    docker run --rm -v "$ROOT/$m:/src:ro" -v lab-m2:/root/.m2 eclipse-temurin:21-jdk \
      sh -c "cp -r /src /work && rm -rf /work/target && cd /work && sh ./mvnw -B -ntp test" || rc=1
  done
  return $rc
}

dast() {
  echo "== DAST against the running stack (docker compose up first) =="
  bash checks/dast.sh
}

case "${1:-all}" in
  secrets) secrets ;;
  sca) sca ;;
  sast) sast ;;
  iac) iac ;;
  tests) tests ;;
  tests-in-docker) tests_in_docker ;;
  dast) dast ;;
  all)
    rc=0
    for c in secrets sca sast iac tests; do "$c" || { echo "!! $c FAILED"; rc=1; }; done
    exit $rc ;;
  *) echo "Usage: $0 secrets|sca|sast|iac|tests|tests-in-docker|dast|all"; exit 2 ;;
esac
