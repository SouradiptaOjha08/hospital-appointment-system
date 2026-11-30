#!/usr/bin/env bash
# Simple load generator through the Ingress (bash + curl + jq), to watch the Grafana dashboard and the HPA react.
#
#   ./scripts/load-test.sh                                  # http://dev.hospital.local, 180 s, 2 workers per user
#   ./scripts/load-test.sh http://dev.hospital.local 300 3  # base URL, seconds, workers per user
#   HOST_HEADER=dev.hospital.local ./scripts/load-test.sh http://127.0.0.1   # when /etc/hosts is not set up
#
# Logs in as the 8 demo users (dev seed) and keeps calling read-only endpoints. Appointment availability is the
# heaviest one (database + a call to doctor-service), so appointment-service's CPU rises and its
# HorizontalPodAutoscaler adds pods. The gateway rate-limits each user (10 requests/s, burst 20), so more than one
# worker per user also produces 429 responses, which the dashboard shows as 4xx. Prints one line every 10 s.
# Status "000" means curl got no HTTP answer at all (connection refused or timeout).

set -uo pipefail
BASE=${1:-http://dev.hospital.local}
DURATION=${2:-180}
PER_USER=${3:-2}
WORK=$(mktemp -d)
# On exit (normal end or Ctrl+C): stop all background workers, then delete the temporary folder.
trap 'kill $(jobs -p) 2>/dev/null; rm -rf "$WORK"' EXIT

HOST_ARGS=()                                    # extra curl arguments, only when a Host header is needed
[[ -n ${HOST_HEADER:-} ]] && HOST_ARGS=(-H "Host: $HOST_HEADER")

# The 8 demo users from the dev seed (README), as "username:password".
USERS="priya:Patient@123 rahul:Patient@123 admin:Admin@123 dr.mehta:Doctor@123 dr.iyer:Doctor@123 dr.kumar:Doctor@123 dr.rao:Doctor@123 dr.nair:Doctor@123"

TOKENS=()
for entry in $USERS; do
  user=${entry%%:*}                             # text before the first ":"
  pass=${entry#*:}                              # text after the first ":"
  token=$(curl -s "${HOST_ARGS[@]}" -H 'Content-Type: application/json' \
            --data "{\"username\":\"$user\",\"password\":\"$pass\"}" "$BASE/api/auth/login" | jq -r '.accessToken // empty')
  [[ -n $token ]] || { echo "login $user failed (is the dev seed loaded?)" >&2; exit 1; }
  TOKENS+=("$token")
done

# Endpoints to call: availability for doctors 1-5 on the next 7 days, plus two cheap list endpoints.
URLS=()
for doctor in 1 2 3 4 5; do
  for days in 1 2 3 4 5 6 7; do
    URLS+=("/api/appointments/availability?doctorId=$doctor&date=$(date -d "+$days days" +%F)")
  done
done
URLS+=("/api/doctors?page=0&size=10" "/api/departments")

END=$((EPOCHSECONDS + DURATION))                # EPOCHSECONDS: bash's built-in clock (no "date" process per loop)

# worker TOKEN START_INDEX OUTPUT_FILE: requests in a loop until END, one HTTP status code per line in OUTPUT_FILE.
worker() {
  local token=$1 i=$2 out=$3
  while (( EPOCHSECONDS < END )); do
    # "Connection: close" makes the SERVER close each connection first. Without it every curl process closes
    # first, the closed sockets wait ~60 s in TIME_WAIT inside the Colima VM (Docker's port-80 proxy), the VM
    # runs out of its ~28,000 ephemeral ports after ~25 s and requests fail with status 000 (phase 11 finding).
    curl -s -o /dev/null -w '%{http_code}\n' --max-time 15 "${HOST_ARGS[@]}" -H 'Connection: close' \
      -H "Authorization: Bearer $token" "$BASE${URLS[i % ${#URLS[@]}]}" >> "$out"
    i=$((i + 1))
  done
}

# Start PER_USER workers per user in the background ("&"); each starts at a different endpoint (n * 7).
n=0
for token in "${TOKENS[@]}"; do
  for _ in $(seq 1 "$PER_USER"); do
    worker "$token" $((n * 7)) "$WORK/worker.$n" &
    n=$((n + 1))
  done
done
echo "$n workers, ${#TOKENS[@]} users, $DURATION s against $BASE"

# counts: "200=1234 429=56" from all worker files (sort | uniq -c counts identical lines)
counts() { cat "$WORK"/worker.* 2>/dev/null | sort | uniq -c | awk '{printf "%s=%s ", $2, $1}'; }

start=$EPOCHSECONDS
last=0
while (( EPOCHSECONDS < END )); do
  sleep 10
  total=$(cat "$WORK"/worker.* 2>/dev/null | wc -l)
  # awk does the division, because bash arithmetic has no decimals
  rate=$(awk -v a="$total" -v b="$last" 'BEGIN {printf "%.1f", (a - b) / 10}')
  printf '%4ds  %7s req/s  status counts so far: %s\n' $((EPOCHSECONDS - start)) "$rate" "$(counts)"
  last=$total
done
wait                                            # let every worker finish its last request
echo "done: $(counts)"
