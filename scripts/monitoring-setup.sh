#!/usr/bin/env bash
# Deploys Prometheus, kube-state-metrics and Grafana into the "monitoring" namespace (idempotent, cluster admin).
# Grafana admin password: random, stored only in the Secret grafana-admin:
#   kubectl -n monitoring get secret grafana-admin -o jsonpath='{.data.password}' | base64 -d; echo
# UIs: http://grafana.hospital.local and http://prometheus.hospital.local (add both to /etc/hosts -> 127.0.0.1).
# Free the RAM when not needed: kubectl -n monitoring scale deploy --all --replicas=0
set -euo pipefail
cd "$(dirname "$0")/.."
CONTEXT=${1:-kind-kind-cluster}
k() { kubectl --context "$CONTEXT" "$@"; }

k apply -f monitoring/namespace.yaml
if ! k -n monitoring get secret grafana-admin >/dev/null 2>&1; then
  k -n monitoring create secret generic grafana-admin --from-literal=password="$(openssl rand -hex 12)"
fi
k apply -k monitoring
for d in prometheus kube-state-metrics grafana; do
  k -n monitoring rollout status deployment/$d --timeout=300s
done
echo "Grafana: http://grafana.hospital.local (admin; password: see the comment at the top of this script)"
