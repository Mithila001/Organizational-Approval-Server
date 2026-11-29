#!/usr/bin/env bash
set -euo pipefail
: "${OAS_CI_PG_PORT:?Set the isolated OpenAPI PostgreSQL port}"
: "${PGPASSWORD:?Set the isolated PostgreSQL administrative password}"

temp=$(mktemp -d)
java_temp=$temp
if command -v cygpath >/dev/null 2>&1; then
  java_temp=$(cygpath -w "$temp")
fi
server_pid=
cleanup() {
  if [[ -n "$server_pid" ]]; then
    kill "$server_pid" 2>/dev/null || true
    wait "$server_pid" 2>/dev/null || true
  fi
  rm -rf -- "$temp"
}
trap cleanup EXIT

db_password=$(openssl rand -hex 24)
psql -X -h 127.0.0.1 -p "$OAS_CI_PG_PORT" -U postgres -d postgres -v ON_ERROR_STOP=1 <<SQL
CREATE ROLE oas_export LOGIN PASSWORD '$db_password';
ALTER DATABASE oas_openapi OWNER TO oas_export;
SQL

openssl genpkey -quiet -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$temp/private.pem"
openssl pkey -in "$temp/private.pem" -pubout -out "$temp/public.pem"
bootstrap=$(openssl rand -hex 24)
changed=$(openssl rand -hex 24)
port=18080
base="http://127.0.0.1:$port"
jar=(target/server-*.jar)

SPRING_PROFILES_ACTIVE=dev \
SPRING_DATASOURCE_URL="jdbc:postgresql://127.0.0.1:$OAS_CI_PG_PORT/oas_openapi" \
SPRING_DATASOURCE_USERNAME=oas_export SPRING_DATASOURCE_PASSWORD="$db_password" \
OAS_SCANNER_ENABLED=false OAS_MEDIA_ROOT="$java_temp/media" OAS_LOG_ROOT="$java_temp/logs" \
OAS_JWT_ENABLED=true OAS_JWT_ISSUER=oas-ci OAS_JWT_AUDIENCE=oas-ci \
OAS_JWT_PRIVATE_KEY="$java_temp/private.pem" OAS_JWT_PUBLIC_KEY="$java_temp/public.pem" \
OAS_BOOTSTRAP_ENABLED=true OAS_BOOTSTRAP_USERNAME=openapi-operator \
OAS_BOOTSTRAP_DISPLAY_NAME="OpenAPI CI operator" OAS_BOOTSTRAP_PASSWORD="$bootstrap" \
java -jar "${jar[0]}" --server.address=127.0.0.1 --server.port="$port" >"$temp/server.log" 2>&1 &
server_pid=$!

for attempt in {1..60}; do
  if curl -fsS --max-time 5 "$base/api/v1/health" >/dev/null 2>&1; then break; fi
  if ! kill -0 "$server_pid" 2>/dev/null || [[ "$attempt" == 60 ]]; then
    echo "Isolated OpenAPI application failed readiness" >&2
    exit 1
  fi
  sleep 2
done

login() {
  local csrf
  csrf=$(curl -fsS -b "$temp/cookies" -c "$temp/cookies" "$base/api/v1/auth/csrf" | python -c 'import json,sys; print(json.load(sys.stdin)["token"])')
  curl -fsS -b "$temp/cookies" -c "$temp/cookies" -H "X-XSRF-TOKEN: $csrf" \
    -H 'Content-Type: application/json' \
    --data "$(printf '{"username":"openapi-operator","password":"%s"}' "$1")" \
    "$base/api/v1/auth/login" | python -c 'import json,sys; print(json.load(sys.stdin)["accessToken"])'
}

expect_problem() {
  local status=$1 code=$2 actual
  shift 2
  actual=$(curl -sS --max-time 10 -o "$temp/problem.json" -w '%{http_code} %{content_type}' "$@")
  if [[ "$actual" != "$status application/problem+json"* ]]; then
    echo "Expected HTTP $status Problem Details, received $actual" >&2
    exit 1
  fi
  python -c 'import json,sys; p=json.load(open(sys.argv[1])); assert p["status"] == int(sys.argv[2]) and p["code"] == sys.argv[3] and p.get("requestId"), (p.get("status"), p.get("code"))' "$temp/problem.json" "$status" "$code"
}

expect_problem 401 AUTH_REQUIRED "$base/v3/api-docs"
expect_problem 401 AUTH_REQUIRED -H 'Authorization: Bearer invalid-jwt' "$base/api/v1/auth/me"
expect_problem 403 FORBIDDEN -X POST "$base/api/v1/auth/logout"
token=$(login "$bootstrap")
expect_problem 403 PASSWORD_CHANGE_REQUIRED -H "Authorization: Bearer $token" "$base/v3/api-docs"
curl -fsS -H "Authorization: Bearer $token" -H 'Content-Type: application/json' \
  --data "$(printf '{"currentPassword":"%s","newPassword":"%s"}' "$bootstrap" "$changed")" \
  "$base/api/v1/auth/change-password"
expect_problem 401 AUTH_REQUIRED -H "Authorization: Bearer $token" "$base/api/v1/auth/me"
token=$(login "$changed")
expect_problem 400 INVALID_REQUEST -H "Authorization: Bearer $token" "$base/api/v1/users?search=$(printf '%0130d' 0)"
expect_problem 404 RESOURCE_NOT_FOUND -H "Authorization: Bearer $token" "$base/api/v1/letters/00000000-0000-0000-0000-000000000001"
curl -fsS -H "Authorization: Bearer $token" "$base/v3/api-docs" >"$temp/openapi.json"
python scripts/verify_routes.py "$temp/openapi.json"
normalize() {
  python -c 'import json,sys; data=json.load(open(sys.argv[1],encoding="utf-8")); data.pop("servers",None); print(json.dumps(data,sort_keys=True,indent=2))' "$1"
}
normalize "$temp/openapi.json" >"$temp/runtime.json"
if [[ ${1:-} == --export ]]; then
  cp "$temp/runtime.json" docs/api/openapi.json
  exit 0
fi
normalize docs/api/openapi.json >"$temp/baseline.json"
diff -u "$temp/baseline.json" "$temp/runtime.json"
