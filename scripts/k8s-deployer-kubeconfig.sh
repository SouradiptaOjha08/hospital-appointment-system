#!/usr/bin/env bash
# Writes a kubeconfig for the jenkins-deployer ServiceAccount (k8s/platform) with one context per
# environment (hospital-dev, hospital-prod). Jenkins stores this FILE as a credential; it is not cluster-admin.
#   usage: ./scripts/k8s-deployer-kubeconfig.sh <output-file> [--internal]
#   --internal: API server address as seen from containers on the "kind" Docker network (Jenkins in Docker)
# Run as a cluster admin. Never commit the output (kubeconfig* is git-ignored).
set -euo pipefail
OUT=${1:?output file, e.g. jenkins-kubeconfig}
CLUSTER=kind-cluster
ADMIN_CONTEXT="kind-${CLUSTER}"

server=$(kind get kubeconfig --name "$CLUSTER" ${2:+--internal} | awk '/server:/ {print $2; exit}')
ca=$(kubectl --context "$ADMIN_CONTEXT" -n hospital-dev get secret jenkins-deployer-token -o jsonpath='{.data.ca\.crt}')

umask 077
cat > "$OUT" <<YAML
apiVersion: v1
kind: Config
clusters:
  - name: $CLUSTER
    cluster:
      server: $server
      certificate-authority-data: $ca
users:
YAML
for env in dev prod; do
  token=$(kubectl --context "$ADMIN_CONTEXT" -n "hospital-$env" get secret jenkins-deployer-token -o jsonpath='{.data.token}' | base64 -d)
  printf '  - name: jenkins-deployer-%s\n    user:\n      token: %s\n' "$env" "$token" >> "$OUT"
done
echo "contexts:" >> "$OUT"
for env in dev prod; do
  printf '  - name: hospital-%s\n    context: { cluster: %s, namespace: hospital-%s, user: jenkins-deployer-%s }\n' \
    "$env" "$CLUSTER" "$env" "$env" >> "$OUT"
done
echo "current-context: hospital-dev" >> "$OUT"
echo "wrote $OUT (contexts: hospital-dev, hospital-prod; server $server)"
