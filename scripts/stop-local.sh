#!/usr/bin/env bash
# Stops the services started by run-local.sh (graceful shutdown: SIGTERM, then up to 30 s).
set -uo pipefail

LOG_DIR="$(cd "$(dirname "$0")/.." && pwd)/target/local-run"
for pid_file in "$LOG_DIR"/*.pid; do
  [ -e "$pid_file" ] || { echo "nothing to stop"; exit 0; }
  name="$(basename "$pid_file" .pid)"
  pid="$(cat "$pid_file")"
  if kill "$pid" 2>/dev/null; then
    for _ in $(seq 1 30); do kill -0 "$pid" 2>/dev/null || break; sleep 1; done
    echo "stopped $name"
  fi
  rm -f "$pid_file"
done
