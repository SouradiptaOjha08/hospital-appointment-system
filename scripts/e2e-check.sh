#!/usr/bin/env bash
# End-to-end checks through the API gateway, as a real client would call it (bash + curl + jq only).
#
#   ./scripts/e2e-check.sh                                  # Docker Compose: http://localhost:8080, all checks
#   ./scripts/e2e-check.sh http://dev.hospital.local        # Kubernetes dev, through the NGINX Ingress
#   ./scripts/e2e-check.sh http://dev.hospital.local race   # one group only: flow | race | idem | ratelimit
#   HOST_HEADER=dev.hospital.local ./scripts/e2e-check.sh http://127.0.0.1   # when /etc/hosts is not set up
#
# Needs the demo seed data (dev or Compose), because it logs in as the README demo users.
#   flow       book, replay with the same Idempotency-Key, 409 taken slot, 422 non-slot time, confirm,
#              reschedule, cancel, rebook the cancelled slot, 401 without a token
#   race       10 new patients book the same slot at the same moment, 3 rounds: expect 1 x 201 + 9 x 409
#   idem       6 parallel requests with one Idempotency-Key: expect 6 x 201 and a single appointment
#   ratelimit  40 parallel requests from one user: expect some 429 from the gateway
# Exit code 1 if any check fails.

set -uo pipefail                       # no "-e": a failed check is counted and reported, it does not stop the run
BASE=${1:-http://localhost:8080}
GROUP=${2:-all}
PASS=0
FAIL=0
WORK=$(mktemp -d)                      # temporary folder for response bodies and parallel results
trap 'rm -rf "$WORK"' EXIT             # delete it however the script ends

# ---------------------------------------------------------------------------------------------------------
# call METHOD PATH [TOKEN] [JSON_BODY] [EXTRA_HEADER]
# Sends one request and sets two variables: STATUS (HTTP code) and BODY (response text).
# Each (sub)shell writes to its own file ($BASHPID), so parallel calls never overwrite each other.
call() {
  local method=$1 path=$2 token=${3:-} data=${4:-} extra=${5:-}
  local out="$WORK/body.$BASHPID"
  local args=(-s -o "$out" -w '%{http_code}' -X "$method" -H 'Content-Type: application/json')
  [[ -n ${HOST_HEADER:-} ]] && args+=(-H "Host: $HOST_HEADER")
  [[ -n $token ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n $extra ]] && args+=(-H "$extra")
  [[ -n $data ]] && args+=(--data "$data")
  STATUS=$(curl "${args[@]}" "$BASE$path")
  BODY=$(cat "$out" 2>/dev/null)
}

# check NAME EXIT_CODE [DETAIL]  - EXIT_CODE is $? of a test: 0 = passed
check() {
  if [[ $2 -eq 0 ]]; then
    PASS=$((PASS + 1)); echo "PASS $1${3:+  [$3]}"
  else
    FAIL=$((FAIL + 1)); echo "FAIL $1${3:+  [$3]}"
  fi
}

# login USERNAME PASSWORD  -> prints the access token. It runs inside $( ), so its "exit 1" only ends that
# sub-shell: callers write  token=$(login ...) || exit 1  to stop the whole script on a failed login.
login() {
  call POST /api/auth/login "" "{\"username\":\"$1\",\"password\":\"$2\"}"
  [[ $STATUS == 200 ]] || { echo "login $1 failed: HTTP $STATUS ${BODY:0:200}" >&2; exit 1; }
  jq -r .accessToken <<<"$BODY"
}

# weekday_from N  -> the first Monday-Friday date that is at least N days from today (YYYY-MM-DD)
weekday_from() {
  local n=$1
  while [[ $(date -d "+$n days" +%u) -ge 6 ]]; do n=$((n + 1)); done   # %u: 1 = Monday ... 7 = Sunday
  date -d "+$n days" +%F
}

# free_slots DOCTOR_ID DATE TOKEN  -> one free slot start time per line (e.g. 2026-12-02T09:00:00)
free_slots() {
  call GET "/api/appointments/availability?doctorId=$1&date=$2" "$3"
  [[ $STATUS == 200 ]] || { echo "availability failed: $STATUS $BODY" >&2; exit 1; }
  jq -r '.available[].start' <<<"$BODY"
}

uuid() { cat /proc/sys/kernel/random/uuid; }     # a random UUID from the Linux kernel, for Idempotency-Key

# ---------------------------------------------------------------------------------------------------------
flow() {
  local priya mehta rahul date first second key id1 id2 aid rid now slots=()
  priya=$(login priya Patient@123) || exit 1
  mehta=$(login dr.mehta Doctor@123) || exit 1
  rahul=$(login rahul Patient@123) || exit 1

  call GET /api/patients/me "$priya"
  [[ $STATUS == 200 ]]; check "patients/me" $? "$(jq -r '.firstName // .' <<<"$BODY")"

  # First weekday 3..29 days ahead on which Dr Mehta (doctor 1) has at least two free slots (skips leave days).
  for ahead in $(seq 3 29); do
    date=$(weekday_from "$ahead")
    mapfile -t slots < <(free_slots 1 "$date" "$priya")    # mapfile: read the lines into a bash array
    (( ${#slots[@]} >= 2 )) && break
  done
  (( ${#slots[@]} >= 2 )) || { echo "no weekday with two free slots for doctor 1" >&2; exit 1; }
  first=${slots[0]}
  second=${slots[1]}

  key=$(uuid)
  call POST /api/appointments "$priya" "{\"doctorId\":1,\"slotStart\":\"$first\",\"reason\":\"Chest pain\"}" "Idempotency-Key: $key"
  id1=$(jq -r '.id // empty' <<<"$BODY")
  [[ $STATUS == 201 ]]; check "book -> 201" $? "$STATUS"

  # Same request, same Idempotency-Key: the service must return the SAME appointment, not book a second one.
  call POST /api/appointments "$priya" "{\"doctorId\":1,\"slotStart\":\"$first\",\"reason\":\"Chest pain\"}" "Idempotency-Key: $key"
  id2=$(jq -r '.id // empty' <<<"$BODY")
  [[ $STATUS =~ ^20[01]$ && -n $id1 && $id2 == "$id1" ]]; check "replay same Idempotency-Key -> same appointment" $? "$STATUS"

  call POST /api/appointments "$rahul" "{\"doctorId\":1,\"slotStart\":\"$first\"}"
  [[ $STATUS == 409 ]]; check "taken slot -> 409" $? "$(jq -r '.code // .' <<<"$BODY")"

  # ${first:0:11} = the first 11 characters ("2026-12-02T"); 09:07 is not on a 30-minute slot boundary.
  call POST /api/appointments "$priya" "{\"doctorId\":1,\"slotStart\":\"${first:0:11}09:07\"}"
  [[ $STATUS == 422 ]]; check "non-slot time -> 422" $? "$(jq -r '.code // .' <<<"$BODY")"

  # Capture first, then grep: piping straight into "grep -q" can end in SIGPIPE and flip the result.
  now=$(free_slots 1 "$date" "$priya")
  ! grep -qxF "$first" <<<"$now"; check "booked slot no longer offered" $?

  aid=$id1
  call PATCH "/api/appointments/$aid/status" "$mehta" '{"status":"CONFIRMED"}'
  [[ $STATUS == 200 && $(jq -r .status <<<"$BODY") == CONFIRMED ]]; check "doctor confirms -> CONFIRMED" $? "$STATUS"

  call POST "/api/appointments/$aid/reschedule" "$priya" "{\"newSlotStart\":\"$second\"}"
  rid=$(jq -r ".id // \"$aid\"" <<<"$BODY")
  [[ $STATUS == 200 ]]; check "reschedule -> 200" $? "$STATUS"

  now=$(free_slots 1 "$date" "$priya")
  grep -qxF "$first" <<<"$now"; check "old slot offered again" $?

  call POST "/api/appointments/$rid/cancel" "$priya" '{"reason":"Feeling better"}'
  [[ $STATUS == 200 && $(jq -r .status <<<"$BODY") == CANCELLED ]]; check "cancel -> CANCELLED" $? "$STATUS"

  # The cancelled slot must be bookable again (the unique index ignores cancelled appointments).
  call POST /api/appointments "$priya" "{\"doctorId\":1,\"slotStart\":\"$second\"}"
  [[ $STATUS == 201 ]]; check "rebook cancelled slot -> 201" $? "$STATUS"

  call GET "/api/appointments?from=$date&to=$date" "$mehta"
  [[ $STATUS == 200 ]]; check "doctor lists own appointments" $? "$STATUS"

  call GET /api/appointments
  [[ $STATUS == 401 && $(jq -r '.type // empty' <<<"$BODY") != "" ]]; check "no token -> 401 ProblemDetail" $? "$STATUS"
}

# new_patients N  -> registers N new users with a patient profile and fills the global array TOKENS
new_patients() {
  local stamp user i token
  stamp=$(date +%s)
  TOKENS=()
  for i in $(seq 0 $(($1 - 1))); do
    user="e2e${stamp}${i}"
    call POST /api/auth/register "" "{\"username\":\"$user\",\"email\":\"$user@example.com\",\"password\":\"Patient@123\"}"
    [[ $STATUS == 201 ]] || { echo "register failed: $STATUS $BODY" >&2; exit 1; }
    token=$(login "$user" Patient@123) || exit 1
    TOKENS+=("$token")
    call POST /api/patients/me "$token" \
      "{\"firstName\":\"Test\",\"lastName\":\"Patient$i\",\"dateOfBirth\":\"1990-01-01\",\"gender\":\"MALE\",\"phone\":\"98765432$(printf %02d "$i")\",\"email\":\"$user@example.com\"}"
    [[ $STATUS == 201 ]] || { echo "create profile failed: $STATUS $BODY" >&2; exit 1; }
    sleep 0.15                         # stay under the gateway's rate limit for anonymous calls while setting up
  done
}

race() {
  local priya round ahead slot i codes created conflicts
  new_patients 10
  priya=$(login priya Patient@123) || exit 1
  for round in 1 2 3; do
    slot=""
    for ahead in $(seq 0 19); do       # Dr Rao (doctor 4, Mon-Fri): the last free slot of some weekday
      slot=$(free_slots 4 "$(weekday_from $((8 + 7 * round + ahead)))" "$priya" | tail -1)
      [[ -n $slot ]] && break
    done
    sleep 2.5                          # let the rate-limit buckets refill
    # All 10 patients book the same slot at the same moment: "&" starts each call in the background,
    # "wait" waits for all of them. Each background job writes its HTTP status into its own file.
    for i in "${!TOKENS[@]}"; do
      ( call POST /api/appointments "${TOKENS[$i]}" "{\"doctorId\":4,\"slotStart\":\"$slot\"}"; echo "$STATUS" > "$WORK/race.$i" ) &
    done
    wait
    codes=$(cat "$WORK"/race.* | sort | tr '\n' ' ')
    created=$(grep -c '^201$' "$WORK"/race.* | awk -F: '{s+=$2} END {print s}')
    conflicts=$(grep -c '^409$' "$WORK"/race.* | awk -F: '{s+=$2} END {print s}')
    [[ $created -eq 1 && $conflicts -eq 9 ]]; check "race $round: 10 parallel on $slot -> 1 x 201 + 9 x 409" $? "$codes"
    rm -f "$WORK"/race.*
  done
}

idem() {
  local priya slot key i codes ids
  new_patients 1
  priya=$(login priya Patient@123) || exit 1
  slot=$(free_slots 1 "$(weekday_from 5)" "$priya" | tail -1)
  key=$(uuid)
  sleep 2.5
  # 6 identical requests with the same Idempotency-Key at the same moment (a client retrying very fast).
  for i in 1 2 3 4 5 6; do
    ( call POST /api/appointments "${TOKENS[0]}" "{\"doctorId\":1,\"slotStart\":\"$slot\"}" "Idempotency-Key: $key"
      echo "$STATUS $(jq -r '.id // "none"' <<<"$BODY")" > "$WORK/idem.$i" ) &
  done
  wait
  codes=$(cut -d' ' -f1 "$WORK"/idem.* | sort | tr '\n' ' ')
  ids=$(cut -d' ' -f2 "$WORK"/idem.* | sort -u | tr '\n' ' ')
  [[ $(grep -c '^201 ' "$WORK"/idem.* | awk -F: '{s+=$2} END {print s}') -eq 6 && $(wc -w <<<"$ids") -eq 1 ]]
  check "6 parallel with one Idempotency-Key -> 6 x 201, one appointment" $? "$codes ids=$ids"
}

ratelimit() {
  local rahul i ok limited
  rahul=$(login rahul Patient@123) || exit 1
  sleep 3
  # 40 requests at once from ONE user: the gateway allows a burst of 20, then answers 429 Too Many Requests.
  for i in $(seq 1 40); do
    ( call GET /api/departments "$rahul"; echo "$STATUS" > "$WORK/rl.$i" ) &
  done
  wait
  ok=$(cat "$WORK"/rl.* | grep -c '^200$')
  limited=$(cat "$WORK"/rl.* | grep -c '^429$')
  [[ $limited -gt 0 && $ok -ge 20 ]]; check "40 parallel -> some 429 from the gateway" $? "200=$ok 429=$limited"
}

# ---------------------------------------------------------------------------------------------------------
case $GROUP in
  all)       flow; race; idem; ratelimit ;;
  flow)      flow ;;
  race)      race ;;
  idem)      idem ;;
  ratelimit) ratelimit ;;
  *)         echo "unknown group '$GROUP' (flow | race | idem | ratelimit | all)" >&2; exit 2 ;;
esac

echo
echo "$PASS/$((PASS + FAIL)) passed"
[[ $FAIL -eq 0 ]]                      # exit code 0 only if nothing failed
