#!/usr/bin/env bash
# Creates the two git-ignored inputs of docker-compose.yml, only if they do not exist yet:
#   .env                     random DB passwords (from .env.example)
#   secrets/jwt-private.pem  RSA key auth-service signs JWTs with
# Dev only: production keys/passwords live in Kubernetes Secrets (phase 8).
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ ! -f .env ]]; then
  cp .env.example .env
  for var in MYSQL_ROOT_PASSWORD AUTH_DB_PASSWORD PATIENT_DB_PASSWORD DOCTOR_DB_PASSWORD APPOINTMENT_DB_PASSWORD; do
    sed -i.bak "s/^${var}=.*/${var}=$(openssl rand -hex 16)/" .env
  done
  rm -f .env.bak
  echo "created .env"
else
  echo ".env exists, left unchanged"
fi

mkdir -p secrets
if [[ ! -f secrets/jwt-private.pem ]]; then
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out secrets/jwt-private.pem 2>/dev/null
  # Compose bind-mounts file secrets with the host file's permissions; the container runs as uid 10001,
  # so the dev key must be world-readable. Never do this with a real key.
  chmod 644 secrets/jwt-private.pem
  echo "created secrets/jwt-private.pem"
else
  echo "secrets/jwt-private.pem exists, left unchanged"
fi
