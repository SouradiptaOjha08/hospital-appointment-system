#!/usr/bin/env bash
# Prepares and starts Jenkins (idempotent). Needs the Kind cluster and k8s/platform (./scripts/kind-setup.sh).
#   ./scripts/jenkins-setup.sh            # pipeline builds the GitHub repository
#   ./scripts/jenkins-setup.sh --offline  # pipeline builds this working copy (committed state), no push needed
# Creates in jenkins/secrets/ (git-ignored): jenkins-admin-password (random), github-token (placeholder; replace
# it with a read-only token if the repository is private), jenkins-kubeconfig
# (jenkins-deployer, API server address as seen from the kind Docker network), sonarqube-token (placeholder
# until ./scripts/sonarqube-setup.sh runs). Writes jenkins/.env (git-ignored): DOCKER_GID and offline settings.
set -euo pipefail
cd "$(dirname "$0")/.."
SECRETS=jenkins/secrets
mkdir -p "$SECRETS"
chmod 700 "$SECRETS"
umask 077
# Secret files are written WITHOUT a trailing newline: JCasC's ${readFile:...} keeps it, and the password
# or token would then end in "\n".

[[ -s $SECRETS/jenkins-admin-password ]] || { printf %s "$(openssl rand -hex 16)" > "$SECRETS/jenkins-admin-password"; echo "created $SECRETS/jenkins-admin-password"; }
[[ -s $SECRETS/sonarqube-token ]] || { printf %s not-configured > "$SECRETS/sonarqube-token"; }
# GitHub token for a private repository: put a fine-grained PAT (this repo, Contents: read-only) into the file
# without echoing it:  read -rs T && printf %s "$T" > jenkins/secrets/github-token && unset T
[[ -s $SECRETS/github-token ]] || { printf %s not-configured > "$SECRETS/github-token"; }
./scripts/k8s-deployer-kubeconfig.sh "$SECRETS/jenkins-kubeconfig" --internal

# GID of the Docker socket as the Docker HOST sees it (inside the Colima VM it is not the laptop's docker group).
docker build -t hospital/jenkins:local jenkins   # compose would demand DOCKER_GID before we know it
docker_gid=$(docker run --rm --entrypoint stat -v /var/run/docker.sock:/var/run/docker.sock \
  hospital/jenkins:local -c %g /var/run/docker.sock)

{
  echo "DOCKER_GID=$docker_gid"
  if [[ $(cat "$SECRETS/github-token") != not-configured ]]; then
    echo "GITHUB_CREDENTIALS_ID=github"
  fi
  if [[ ${1:-} == --offline ]]; then
    echo "GIT_REPO_URL=file:///repo"
    echo "JENKINS_EXTRA_JAVA_OPTS=-Dhudson.plugins.git.GitSCM.ALLOW_LOCAL_CHECKOUT=true"
  fi
} > jenkins/.env

docker compose -f jenkins/docker-compose.yml up -d jenkins
echo -n "waiting for Jenkins"
until curl -fs -o /dev/null http://localhost:8090/login; do echo -n .; sleep 3; done
echo " ready: http://localhost:8090 (user admin, password in $SECRETS/jenkins-admin-password)"
