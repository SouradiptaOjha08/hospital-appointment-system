# Jenkins controller with every tool the Jenkinsfile calls. Build: docker compose -f jenkins/docker-compose.yml build
# JDK 21 comes with the base image; Maven comes from the repo's wrapper (./mvnw, version + SHA-256 pinned there).
FROM jenkins/jenkins:2.580.3-lts-jdk21

USER root

# Tool versions and their SHA-256, copied from the official release checksum files when the versions were chosen.
# A checksum fetched at build time only proves the download is intact; a pinned one also notices a replaced
# binary (the Trivy release itself was briefly compromised in March 2026, ADR 29).
ARG KUBECTL_VERSION=v1.33.13
ARG KUBECTL_SHA256=316d712726d857c20744c57cb36aa47cfc79bc0af7e82cebf3780244b654c073
ARG KUSTOMIZE_VERSION=v5.8.3
ARG KUSTOMIZE_SHA256=cb9e31198d3f63b44848bd0afc4c8efc56e6cfef9c93a4a39a211940e6decd61
ARG KIND_VERSION=v0.29.0
ARG KIND_SHA256=c72eda46430f065fb45c5f70e7c957cc9209402ef309294821978677c8fb3284
ARG TRIVY_VERSION=0.76.2
ARG TRIVY_SHA256=bc0fc726e017b8927a62b2d3531d7a84ee01769daf5c99ed866dced54089fdbf

# Docker CLI + buildx from Docker's apt repository. Only the CLIENT: builds run on the host's Docker daemon
# through the mounted /var/run/docker.sock. jq/curl: smoke test; unzip: Maven wrapper.
RUN apt-get update \
 && apt-get install -y --no-install-recommends ca-certificates curl gnupg jq unzip \
 && install -m 0755 -d /etc/apt/keyrings \
 && curl -fsSL https://download.docker.com/linux/debian/gpg -o /etc/apt/keyrings/docker.asc \
 && echo "deb [arch=amd64 signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/debian $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
      > /etc/apt/sources.list.d/docker.list \
 && apt-get update \
 && apt-get install -y --no-install-recommends docker-ce-cli docker-buildx-plugin \
 && rm -rf /var/lib/apt/lists/*

RUN set -eu; cd /tmp \
 && curl -fsSLo kubectl "https://dl.k8s.io/release/${KUBECTL_VERSION}/bin/linux/amd64/kubectl" \
 && echo "${KUBECTL_SHA256}  kubectl" | sha256sum -c - \
 && install -m 0755 kubectl /usr/local/bin/kubectl \
 && curl -fsSLo kustomize.tgz "https://github.com/kubernetes-sigs/kustomize/releases/download/kustomize%2F${KUSTOMIZE_VERSION}/kustomize_${KUSTOMIZE_VERSION}_linux_amd64.tar.gz" \
 && echo "${KUSTOMIZE_SHA256}  kustomize.tgz" | sha256sum -c - \
 && tar -xzf kustomize.tgz kustomize && install -m 0755 kustomize /usr/local/bin/kustomize \
 && curl -fsSLo kind "https://github.com/kubernetes-sigs/kind/releases/download/${KIND_VERSION}/kind-linux-amd64" \
 && echo "${KIND_SHA256}  kind" | sha256sum -c - \
 && install -m 0755 kind /usr/local/bin/kind \
 && curl -fsSLo trivy.tgz "https://github.com/aquasecurity/trivy/releases/download/v${TRIVY_VERSION}/trivy_${TRIVY_VERSION}_Linux-64bit.tar.gz" \
 && echo "${TRIVY_SHA256}  trivy.tgz" | sha256sum -c - \
 && tar -xzf trivy.tgz trivy && install -m 0755 trivy /usr/local/bin/trivy \
 && rm -f /tmp/kubectl /tmp/kustomize* /tmp/kind /tmp/trivy*

# Offline mode checks out the bind-mounted repo (file:///repo), owned by the host user: let git trust it.
RUN git config --system --add safe.directory '*'

USER jenkins

# Plugins resolved at image build (versions pinned in plugins.txt, dependencies resolved by the CLI).
COPY --chown=jenkins:jenkins plugins.txt /usr/share/jenkins/ref/plugins.txt
RUN jenkins-plugin-cli --plugin-file /usr/share/jenkins/ref/plugins.txt

# Configuration as code: users, credentials, SonarQube server and the pipeline job (no setup wizard, no clicking).
COPY --chown=jenkins:jenkins casc.yaml /usr/share/jenkins/casc.yaml
ENV CASC_JENKINS_CONFIG=/usr/share/jenkins/casc.yaml
