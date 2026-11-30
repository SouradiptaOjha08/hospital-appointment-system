#!/usr/bin/env bash
# One-time cluster preparation (idempotent, safe to re-run):
#   1. create the Kind cluster from kind/kind-cluster.yaml unless it already exists
#   2. NGINX Ingress Controller (kind flavour) on the control-plane node, which owns host ports 80/443
#   3. metrics-server (needed by the HorizontalPodAutoscaler and `kubectl top`)
#   4. namespaces, quotas, limits and the jenkins-deployer RBAC (k8s/platform, needs cluster-admin)
set -euo pipefail
cd "$(dirname "$0")/.."

CLUSTER=kind-cluster
CONTEXT="kind-${CLUSTER}"
# ingress-nginx stopped receiving releases in March 2026; v1.15.1 is the final one (ADR 26).
INGRESS_NGINX_VERSION=controller-v1.15.1
METRICS_SERVER_VERSION=v0.9.1

if ! kind get clusters 2>/dev/null | grep -qx "$CLUSTER"; then
  kind create cluster --config kind/kind-cluster.yaml
fi
k() { kubectl --context "$CONTEXT" "$@"; }

# Right after `colima start` the API server needs a few seconds; kubectl would fail with "Forbidden: unknown".
for _ in $(seq 1 60); do k get --raw /readyz >/dev/null 2>&1 && break; sleep 3; done

# Multi-node Kind clusters can come back from a Docker/Colima restart with the node containers on different IPs.
# The control-plane kubelet then still dials the API server at its OLD IP (now another node's), the node stays
# NotReady and the Ingress on it stops answering. Point it at the container's DNS name, which survives restarts.
cp_node="${CLUSTER}-control-plane"
if docker exec "$cp_node" grep -qE 'server: https://[0-9.]+:6443' /etc/kubernetes/kubelet.conf; then
  docker exec "$cp_node" sh -c "sed -i -E 's#server: https://[0-9.]+:6443#server: https://${cp_node}:6443#' \
    /etc/kubernetes/kubelet.conf && systemctl restart kubelet"
  echo "control-plane kubelet now uses https://${cp_node}:6443"
fi
k wait --for=condition=Ready node --all --timeout=180s

# A cluster created without the kubeadm patch above lacks the label; add it so the controller can schedule.
k label node "${CLUSTER}-control-plane" ingress-ready=true --overwrite

k apply -f "https://raw.githubusercontent.com/kubernetes/ingress-nginx/${INGRESS_NGINX_VERSION}/deploy/static/provider/kind/deploy.yaml"
# The controller listens on hostPort 80/443, which only the control-plane container publishes. The v1.15.1
# kind manifest tolerates the control-plane taint but no longer selects that node, so it can land on a worker
# (connection reset on http://hospital.local). Pin it to the ingress-ready node.
k -n ingress-nginx patch deployment ingress-nginx-controller --type=merge \
  -p '{"spec":{"template":{"spec":{"nodeSelector":{"kubernetes.io/os":"linux","ingress-ready":"true"}}}}}'

k apply -f "https://github.com/kubernetes-sigs/metrics-server/releases/download/${METRICS_SERVER_VERSION}/components.yaml"
# Kind's kubelets use self-signed serving certificates; metrics-server must not verify them (local clusters only).
if ! k -n kube-system get deploy metrics-server -o jsonpath='{.spec.template.spec.containers[0].args}' | grep -q kubelet-insecure-tls; then
  k -n kube-system patch deployment metrics-server --type=json \
    -p '[{"op":"add","path":"/spec/template/spec/containers/0/args/-","value":"--kubelet-insecure-tls"}]'
fi

k apply -k k8s/platform/dev
k apply -k k8s/platform/prod

k -n ingress-nginx rollout status deployment/ingress-nginx-controller --timeout=180s
k -n kube-system rollout status deployment/metrics-server --timeout=180s
echo "Cluster ready. Next: ./scripts/k8s-create-secrets.sh hospital-dev && kubectl apply -k k8s/overlays/dev"
