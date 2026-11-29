#!/usr/bin/env bash
# Starts SonarQube and connects it to Jenkins (idempotent):
#   1. replaces the default admin/admin password with a random one (jenkins/secrets/sonarqube-admin-password)
#   2. creates the analysis token Jenkins uses (jenkins/secrets/sonarqube-token) and restarts Jenkins to load it
#   3. registers the webhook that reports quality-gate results back to Jenkins (waitForQualityGate)
set -euo pipefail
cd "$(dirname "$0")/.."
SECRETS=jenkins/secrets
SONAR=http://localhost:9000
umask 077

docker compose -f jenkins/docker-compose.yml --profile sonar up -d sonarqube
echo -n "waiting for SonarQube"
until [[ $(curl -fs "$SONAR/api/system/status" | jq -r .status 2>/dev/null) == UP ]]; do echo -n .; sleep 5; done
echo " up"

if [[ ! -s $SECRETS/sonarqube-admin-password ]]; then
  # SonarQube's policy: 12+ characters with upper case, lower case, digit and special character.
  password="$(openssl rand -hex 12)Aa1!"
  curl -fsS -u admin:admin -X POST "$SONAR/api/users/change_password" \
    --data-urlencode login=admin --data-urlencode previousPassword=admin --data-urlencode "password=$password"
  printf %s "$password" > "$SECRETS/sonarqube-admin-password"
  echo "admin password changed (stored in $SECRETS/sonarqube-admin-password)"
fi
auth="admin:$(cat "$SECRETS/sonarqube-admin-password")"

if [[ $(cat "$SECRETS/sonarqube-token") == not-configured ]]; then
  curl -fsS -u "$auth" -X POST "$SONAR/api/user_tokens/revoke" --data-urlencode name=jenkins >/dev/null || true
  curl -fsS -u "$auth" -X POST "$SONAR/api/user_tokens/generate" \
    --data-urlencode name=jenkins --data-urlencode type=GLOBAL_ANALYSIS_TOKEN | jq -j .token > "$SECRETS/sonarqube-token"   # -j: no newline
  echo "analysis token created; restarting Jenkins so it reads it"
  docker compose -f jenkins/docker-compose.yml restart jenkins
fi

# SonarQube's SSRF protection rejects webhooks to private addresses, and Jenkins is http://jenkins:8080 on the
# local Docker network. Switched off for THIS laptop instance only (every URL here is ours, nothing is exposed);
# a shared SonarQube would keep it on and call a public Jenkins URL instead (owner's decision, ADR 28).
curl -fsS -u "$auth" -X POST "$SONAR/api/settings/set" \
  --data-urlencode key=sonar.validateWebhooks --data-urlencode value=false

if ! curl -fsS -u "$auth" "$SONAR/api/webhooks/list" | jq -e '.webhooks[] | select(.name == "jenkins")' >/dev/null; then
  curl -fsS -u "$auth" -X POST "$SONAR/api/webhooks/create" \
    --data-urlencode name=jenkins --data-urlencode url=http://jenkins:8080/sonarqube-webhook/ >/dev/null
  echo "webhook -> http://jenkins:8080/sonarqube-webhook/ created"
fi
echo "SonarQube: $SONAR (user admin)"
