#!/usr/bin/env bash
# Smoke test through the Ingress, as a real client: health, login, book an appointment, read it, cancel it
# (so repeated runs leave no data behind), and one negative check. Needs the demo seed (dev).
#   ./scripts/smoke-test.sh http://dev.hospital.local
#   ./scripts/smoke-test.sh http://kind-cluster-control-plane dev.hospital.local   # from Jenkins (Host header)
# Exit code 1 on the first unexpected HTTP status. Needs curl and jq.
set -euo pipefail
BASE=${1:?base URL, e.g. http://dev.hospital.local}
HOST_HEADER=${2:-}
hdr=(-H "Content-Type: application/json")
[[ -n $HOST_HEADER ]] && hdr+=(-H "Host: $HOST_HEADER")
body=$(mktemp)
trap 'rm -f "$body"' EXIT

# request <expected-status> <method> <path> [token] [json-body] [extra header]; response body in $body
request() {
  local expected=$1 method=$2 path=$3 token=${4:-} data=${5:-} extra=${6:-}
  local args=(-s -o "$body" -w '%{http_code}' -X "$method" "${hdr[@]}")
  [[ -n $token ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n $extra ]] && args+=(-H "$extra")
  [[ -n $data ]] && args+=(--data "$data")
  local status
  status=$(curl "${args[@]}" "$BASE$path")
  if [[ $status != "$expected" ]]; then
    echo "FAIL $method $path -> $status (expected $expected): $(head -c 400 "$body")"
    exit 1
  fi
  echo "PASS $method $path -> $status"
}

# The Ingress may need a few seconds to pick up new pod endpoints after a rollout.
for _ in $(seq 1 20); do
  [[ $(curl -s -o /dev/null -w '%{http_code}' "${hdr[@]}" "$BASE/actuator/health/readiness") == 200 ]] && break
  sleep 3
done
request 200 GET /actuator/health/readiness

request 200 POST /api/auth/login "" '{"username":"priya","password":"Patient@123"}'
token=$(jq -r .accessToken "$body")
request 200 GET /api/patients/me "$token"

# First weekday from tomorrow on where Dr Mehta (doctor 1, Mon-Fri) has a free slot; take the last one.
slot=""
for days in $(seq 1 21); do
  day=$(date -d "+$days days" +%F)
  [[ $(date -d "$day" +%u) -ge 6 ]] && continue
  request 200 GET "/api/appointments/availability?doctorId=1&date=$day" "$token" >/dev/null
  slot=$(jq -r '.available[-1].start // empty' "$body")
  [[ -n $slot ]] && break
done
[[ -n $slot ]] || { echo "FAIL no free slot for doctor 1 in the next 3 weeks"; exit 1; }

request 201 POST /api/appointments "$token" "{\"doctorId\":1,\"slotStart\":\"$slot\",\"reason\":\"smoke test\"}" \
  "Idempotency-Key: $(cat /proc/sys/kernel/random/uuid)"
id=$(jq -r .id "$body")
echo "     booked appointment $id at $slot"
request 200 GET "/api/appointments/$id" "$token"
request 200 POST "/api/appointments/$id/cancel" "$token" '{"reason":"smoke test cleanup"}'
request 401 GET /api/appointments
echo "smoke test passed"
