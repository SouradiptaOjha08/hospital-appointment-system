#!/usr/bin/env bash
# Starts all five services on the 'local' profile (in-memory H2, no Docker, no Redis, no MySQL).
# Build first:  ./mvnw clean package -DskipTests
# Logs:         target/local-run/<service>.log      Stop: ./scripts/stop-local.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
LOG_DIR="$ROOT/target/local-run"
VERSION="0.1.0-SNAPSHOT"
# Order matters only for convenience: services fetch auth-service's JWKS lazily on first request.
SERVICES="auth-service:8081 patient-service:8082 doctor-service:8083 appointment-service:8084 api-gateway:8080"
HEAP="${HEAP:--Xmx256m}"   # 5 JVMs x 256 MB heap fits an 8 GB laptop

mkdir -p "$LOG_DIR"
for entry in $SERVICES; do
  name="${entry%%:*}"; port="${entry##*:}"
  jar="$ROOT/$name/target/$name-$VERSION.jar"
  if [ ! -f "$jar" ]; then
    echo "Missing $jar - run ./mvnw clean package -DskipTests first" >&2
    exit 1
  fi
  if lsof -iTCP:"$port" -sTCP:LISTEN >/dev/null 2>&1; then
    echo "Port $port is already in use (is $name already running?)" >&2
    exit 1
  fi
  SPRING_PROFILES_ACTIVE=local nohup java $HEAP -jar "$jar" > "$LOG_DIR/$name.log" 2>&1 &
  echo "$!" > "$LOG_DIR/$name.pid"
  echo "started $name on :$port (pid $!)"
done

echo "waiting for readiness ..."
for entry in $SERVICES; do
  name="${entry%%:*}"; port="${entry##*:}"
  for _ in $(seq 1 90); do
    if curl -sf "http://localhost:$port/actuator/health/readiness" >/dev/null; then
      echo "  $name ready"
      continue 2
    fi
    sleep 1
  done
  echo "  $name did not become ready - see $LOG_DIR/$name.log" >&2
  exit 1
done

cat <<INFO

All services are up.
  Swagger UI (all services): http://localhost:8080/swagger-ui.html
  Login: curl -s -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \\
           -d '{"username":"priya","password":"Patient@123"}'
  H2 console (per service):  http://localhost:8082/h2-console  (JDBC URL: jdbc:h2:mem:patient_db, user sa)
INFO
