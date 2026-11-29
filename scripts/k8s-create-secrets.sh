#!/usr/bin/env bash
# Creates the two Secrets the manifests expect, in one namespace (run once per namespace, as a cluster admin):
#   hospital-db   MySQL root + one password per service user (random, 32 hex chars)
#   hospital-jwt  private.pem, the RSA key auth-service signs JWTs with
#   hospital-admin  first ADMIN account (user "admin", random password) that auth-service creates when the
#                   environment has no ADMIN yet; ignored where the demo seed already has one (dev)
# Real values never go into Git: the manifests only reference these names (template: k8s/secrets.example.yaml).
# Existing Secrets are left unchanged, because MySQL keeps the passwords it was initialised with on its volume.
#   usage: ./scripts/k8s-create-secrets.sh hospital-dev [kube-context]
set -euo pipefail
NS=${1:?namespace, e.g. hospital-dev}
CONTEXT=${2:-kind-kind-cluster}
k() { kubectl --context "$CONTEXT" -n "$NS" "$@"; }

if k get secret hospital-db >/dev/null 2>&1; then
  echo "secret/hospital-db exists in $NS, left unchanged"
else
  k create secret generic hospital-db \
    --from-literal=MYSQL_ROOT_PASSWORD="$(openssl rand -hex 16)" \
    --from-literal=AUTH_DB_PASSWORD="$(openssl rand -hex 16)" \
    --from-literal=PATIENT_DB_PASSWORD="$(openssl rand -hex 16)" \
    --from-literal=DOCTOR_DB_PASSWORD="$(openssl rand -hex 16)" \
    --from-literal=APPOINTMENT_DB_PASSWORD="$(openssl rand -hex 16)"
fi

if k get secret hospital-jwt >/dev/null 2>&1; then
  echo "secret/hospital-jwt exists in $NS, left unchanged"
else
  tmp=$(mktemp -d)
  trap 'rm -rf "$tmp"' EXIT
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$tmp/private.pem" 2>/dev/null
  k create secret generic hospital-jwt --from-file=private.pem="$tmp/private.pem"
fi

if k get secret hospital-admin >/dev/null 2>&1; then
  echo "secret/hospital-admin exists in $NS, left unchanged"
else
  # 20 hex chars + "A1": satisfies the "letter and digit, 8-72 chars" rule of CreateUserRequest
  k create secret generic hospital-admin \
    --from-literal=BOOTSTRAP_ADMIN_USERNAME=admin \
    --from-literal=BOOTSTRAP_ADMIN_EMAIL=admin@hospital.local \
    --from-literal=BOOTSTRAP_ADMIN_PASSWORD="$(openssl rand -hex 10)A1"
  echo "admin password: kubectl -n $NS get secret hospital-admin -o jsonpath='{.data.BOOTSTRAP_ADMIN_PASSWORD}' | base64 -d"
fi
