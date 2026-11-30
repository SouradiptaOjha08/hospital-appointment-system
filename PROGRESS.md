# PROGRESS

Last updated: 2026-12-01, phase 11.2 done (guide written), 11.3 not started. Branch `main`.
Start a new session with: **"Read PROGRESS.md and continue from phase 11.3"** (read `CLAUDE.md` too, then run
`./mvnw clean verify` before writing anything new).

## Phases

| # | Phase | Status | Commits |
|---|---|---|---|
| 1 | Plan | ✅ approved | – |
| 2 | Skeleton | ✅ | `17905ef` |
| 3 | Auth + Gateway | ✅ | `fd9aeb6`, `36dcf4b` |
| 4 | Patient + Doctor services | ✅ | `0cc3c46`, `5b091e0`, `1f4f338` (time-zone fix) |
| 5 | Appointment service | ✅ | `f08adb0` |
| 6 | API docs + handover | ✅ | see `git log` (docs, Swagger, Postman, this file) |
| 7 | Docker + Docker Compose | ✅ | `feat(docker)` commit, see `git log` |
| 8 | Kubernetes (Kind + Kustomize) | ✅ | `feat(k8s)` commit, see `git log` |
| 9 | Jenkins (Sonar, Trivy, deploy, smoke, rollback) | ✅ | `ci:` commit, see `git log` |
| 10 | Monitoring (Prometheus, Grafana) | ✅ | `feat(monitoring)` commit, see `git log` |
| 11 | Documentation: revised brief (learning guide + manual deployment), see below | 🔄 11.1 + 11.2 done; 11.3 waiting for the owner | 11.1: `refactor(scripts)`; 11.2: 39 `docs:` commits on local branch `study-guide` |

## What was verified, and how

**Automated: `./mvnw clean verify`** (JDK 21, Maven 3.9.16 via wrapper), all green, 235 tests:

| Module | Tests | Line coverage (gate 80 %) |
|---|---|---|
| api-gateway | 33 | 96.5 % |
| auth-service | 38 | 95.6 % |
| patient-service | 22 | 92.7 % |
| doctor-service | 44 | 93.5 % |
| appointment-service | 86 | 94.3 % |

Coverage is measured per module (JaCoCo `check`, BUNDLE, LINE ≥ 0.80, only `*Application` excluded). The gate
was proven to fail the build by adding an untested class (phase 2). Tests run with `-Duser.timezone=Asia/Kolkata`.

**Manual, on the Mac:**
- *local profile* (H2, `./scripts/run-local.sh`): all 5 services ready in ~30 s; Swagger UI at
  `http://localhost:8080/swagger-ui.html` lists all four APIs (checked in a browser); same-origin calls from the
  page work; the Postman collection ran green twice in a row (30 requests, 55 assertions; run with a small Python
  runner because Newman is not installed).
- *docker profile against real MySQL 8.4 + Redis 7.4* (containers in Colima, services run as jars on the host):
  - Flyway V1/V2 + seeds applied, Hibernate `validate` passed for all four schemas, re-start = "up to date".
  - Through the gateway with real RS256 tokens: booking, replay with the same Idempotency-Key, 409 on a taken
    slot, 422 on a non-slot time, availability, confirm, reschedule (atomic), cancel, then rebook of the cancelled
    slot (NULL in the unique index works on InnoDB), role-scoped lists.
  - **Rule 1 race on InnoDB:** 3 rounds × 10 parallel patients on one slot → 1 × 201 + 9 × 409, one row each.
  - **Same Idempotency-Key storm:** 6 parallel retries → 6 × 201, 1 appointment, 1 key row.
  - Redis: typed JSON values under `doctor-service:*`, TTL, eviction on leave change, requests still 200 with
    Redis stopped; gateway rate limiter 40 parallel → 28 × 200 + 12 × 429.
  - patient-service stopped → bookings 503 + `Retry-After: 10`, circuit breaker opened (Prometheus metric),
    appointment-service readiness stayed UP, booking recovered after restart.
  - JSON logs; correlation ID followed from gateway to appointment-service.
- Found and fixed while doing this: TIME columns shifted by +05:30 on MySQL (ADR 16, `1f4f338`); Hibernate logging
  expected unique-index conflicts as ERROR (now INFO business logs).

**Phase 7, on Linux (x86_64), Docker 29.5 + Compose v5.8 inside Colima (VM resized to 6 CPU / 8 GB):**
everything below ran through the gateway against the Compose stack (`docker compose up -d --build --wait`),
JVMs in UTC inside the containers. Check script: a Python runner, not committed (phase 9 adds the smoke test).
- Build: all five images in ~35 s with a warm `~/.m2` cache mount (first build ~65 s per image). Sizes 172–196 MB
  (`eclipse-temurin:21-jre` alone is 122 MB, dependencies layer ~80 MB, application layer ~0.5 MB).
  `docker inspect` user = `10001:10001` for all five.
- Fresh start from an empty volume (`down -v` + `up --wait`): 44 s to all healthy; init script created the four
  schemas/users; Flyway applied 3/3/3/2 migrations + seeds; restart → "Schema … is up to date".
- Booking flow 13/13: patients/me, book 201, replay same Idempotency-Key → same id, 409 `SLOT_ALREADY_BOOKED`,
  422 `SLOT_NOT_AVAILABLE`, confirm, reschedule (old slot free again), cancel, rebook of the cancelled slot, 401.
- Rule 1 race: 3 rounds × 10 parallel new patients on one slot → 1 × 201 + 9 × 409 each round.
- Same Idempotency-Key × 6 in parallel → 6 × 201, one appointment, one key row (counted in MySQL).
- Rate limiter: 40 parallel → 20 × 200 + 20 × 429.
- Redis: typed JSON under `doctor-service:slots::<doctor>:<date>`, TTL ~600 s. Redis stopped → requests still 200
  in 0.6–1 s (**after the fix below**), normal again when it is back.
- patient-service stopped → 503 + `Retry-After: 10` ProblemDetail, `patientService` breaker `open`,
  appointment-service readiness UP; after restart bookings work and both breakers are `closed`.
- JSON logs in containers; correlation ID `X-Correlation-Id` seen in gateway and appointment-service lines.
- Memory after the checks (limit 512 MiB each): gateway 294, auth 311, patient 323, appointment 362,
  doctor 408 MiB; MySQL 510 MiB.
- **Found and fixed:** with the Redis *container* stopped every gateway request took 60 s and ended in 504
  (Lettuce default command timeout; on the Mac Redis was a host port, so it failed instantly). Now
  `spring.data.redis.timeout/connect-timeout: 500ms` in gateway + doctor-service (ADR 22).
- **Found and fixed:** the Maven wrapper failed its SHA-256 check in the JDK image (no `unzip` → it fetches the
  `.tar.gz`, the pin is for the `.zip`). The build stage installs `unzip` (ADR 23).

**Phase 8, Kubernetes** (the user's existing Kind cluster `kind-cluster`, k8s v1.33.1, 1 control plane + 2 workers,
inside Colima; images copied with `kind load docker-image`; checks via `scripts/e2e-check.py` (bash `e2e-check.sh` since phase 11) through the NGINX
Ingress, reached with `kubectl -n ingress-nginx port-forward svc/ingress-nginx-controller 8088:80` + `Host` header,
see open issue 12):
- `./scripts/kind-setup.sh`: ingress-nginx v1.15.1 (pinned to the control-plane node), metrics-server v0.9.1
  (`--kubelet-insecure-tls`), `k8s/platform/{dev,prod}`. Idempotent (re-ran it twice).
- dev: `kubectl apply -k k8s/overlays/dev` (server dry-run clean, `kubectl diff` empty after apply). First install
  2 min (MySQL image pull 72 s; services restart a few times until MySQL is ready). Fresh MySQL volume: init script
  ran, 0 restarts. Rolling restart of all five: 57 s.
- dev through the Ingress, `scripts/e2e-check.py` (now `e2e-check.sh`) all: **18/18** (flow 13, race 3 × (1 × 201 + 9 × 409),
  idempotency 6 × 201 → 1 appointment, rate limit 20 × 200 + 20 × 429). Unknown Host → 404 from NGINX.
- Zero downtime: 452 requests during `rollout restart deploy/api-gateway` → 452 × 200.
- Rollback (as `jenkins-deployer`): image tag that does not exist → new pod `ErrImagePull`, old pod kept serving
  (200), `rollout status` timed out, `rollout undo` restored `:local`.
- HPA: idle → 1 pod; 16 threads directly on appointment-service (728 req/s, 0 errors) → 1 → 3 within ~15 s;
  load stopped → back to 1 after the 120 s window.
- RBAC with the generated kubeconfig (`scripts/k8s-deployer-kubeconfig.sh`): can patch/create deployments, ingresses,
  HPA, `deployments/scale`, read replicasets/pods/logs; cannot delete anything, read Secrets, exec, create roles,
  patch quotas, or touch the other namespace / nodes. A real `apply -k` and `rollout undo` worked with it.
- prod (`apply -k k8s/overlays/prod` as `jenkins-deployer`, dev scaled to 0 first): ready in 50 s; migrations only
  (seed user `priya` → 401), Swagger UI and `/v3/api-docs` → 404, register + login + `auth/me` + patient profile
  201, departments `[]`. Quota used: requests 750m / 1856Mi, limits 7500m / 3712Mi, 7 pods.
- Scale to 0 and back (dev): PVC kept the data (10 appointments, 19 users), flow 13/13 again.
- Compose re-checked from an empty volume after moving the init script: 13/13.
- **Found and fixed:** MySQL init script from a ConfigMap (mode 0644) was *sourced* by the entrypoint and its
  `set -euo pipefail` killed MySQL's first start → `defaultMode: 0555` (ADR 24). ingress-nginx v1.15.1 kind manifest
  scheduled the controller on a worker (no host ports) → nodeSelector patch in the setup script (ADR 26).

**Bootstrap admin (after phase 8, user's choice: "create at startup", ADR 27):** `BootstrapAdminRunner` in
auth-service + 8 tests (unit: off/created/existing admin/invalid settings/race/duplicate/masked toString;
integration: created at startup on H2 without seed, logs in). In prod (as `jenkins-deployer`, dev scaled to 0) via
`http://hospital.local`, 13/13: log line `Created bootstrap admin 'admin'`; admin login 200 (wrong password 401);
admin creates department, DOCTOR login, doctor profile, working hours; a new patient registers, creates a profile,
sees 6 slots and books (201); the doctor lists and confirms it; a patient cannot create an ADMIN (403). Restart of
auth-service → `An ADMIN account exists; bootstrap admin not needed`, still exactly 1 ADMIN. dev (no
`hospital-admin` Secret, optional) starts without errors, flow 13/13, seeded admin logs in.

**Phase 9, Jenkins** (`hospital/jenkins:local` = Jenkins 2.580.3 LTS + Docker CLI 29.10, kubectl 1.33.13, kustomize
5.8.3, kind 0.29.0, Trivy 0.76.2, all SHA-256 pinned; SonarQube Community 26.11; offline mode = job builds the
committed working copy via `file:///repo`):
- `./scripts/jenkins-setup.sh --offline`: image built, JCasC created admin user, 2 credentials, SonarQube server and
  the job; no setup wizard; anonymous → 403. Inside the container: Docker via the socket as uid 1000 + group 991,
  `kubectl` as jenkins-deployer, Ingress reachable at `http://kind-cluster-control-plane` (kind network).
- Build 1: tests + coverage green, **Trivy failed all five images** (11 fixable CRITICAL: Tomcat, Netty,
  BouncyCastle, Spring Framework) → parent-POM overrides + `.trivyignore` for the 3 non-applicable Spring CVEs
  (ADR 30). First Trivy run downloads its DBs (~8 min), later scans ~3 s per image.
- **Build 2: SUCCESS end to end** (RUN_SONAR=false, LOCAL_ONLY=true): tests 72 s, coverage gate 94 % project-wide,
  5 parallel image builds, Trivy clean, `kind load`, deploy dev 61 s, smoke test (login, book, read, cancel, 401)
  3 s, manual approval clicked by the owner in the UI, deploy prod 23 s (prod scaled up from 0, appointment-service
  scaled 0 → 1 by the deploy step), prod readiness through the Ingress. Both namespaces ran `4ed1c1f-2`.
- **Build 3, automatic rollback:** a temporary local commit (never pushed, reverted) gave dev a wrong
  `AUTH_SERVICE_URL`; it deployed fine, the smoke test failed (login 500), `post { failure }` ran `rollout undo` in
  hospital-dev only; dev was back on `4ed1c1f-2` with the previous ConfigMap and the smoke test passed again.
  Prod was not touched (approval and prod stages skipped).
- **Build 5, SonarQube** (`./scripts/sonarqube-setup.sh`: random admin password, default admin/admin rejected,
  analysis token, webhook): analysis 25 s, quality gate OK in 3 s via the webhook, then the full path to the approval
  step. Findings reviewed in ADR 30 (CSRF rule ×8 by design, one false positive, one naming nit).
- **Build 7, from GitHub** (offline mode off, read-only `github` token): checkout of `7939fba`, all stages green,
  prod approved on the owner's instruction, dev and prod both on `7939fba-7`, both readiness 200.
- `./mvnw clean verify` on the host: 195 tests, green.

**Phase 10, monitoring** (`./scripts/monitoring-setup.sh`: Prometheus v3.16.0, kube-state-metrics v2.20.0,
Grafana 13.3.2 in namespace `monitoring`; ~300 MiB together):
- Services now export request-latency histograms (`percentiles-histogram` for `http.server.requests`, 5 ms–10 s):
  `./mvnw clean verify` green (195 tests); images rebuilt (`docker compose build`) and loaded into Kind as
  `:local`, dev rolled out, smoke test passed, patient-service exposes 51 bucket series.
- Prometheus targets: all dev pods `up` via pod discovery (prod at 0 → no targets), kube-state-metrics `up`.
  Every dashboard query returned data (request rate, p95, heap, restarts, HPA replicas, CPU per pod).
- Grafana (through the Ingress): health ok, anonymous API 401, datasource health "Successfully queried the
  Prometheus API", dashboard "Hospital services" (11 panels) provisioned in folder "Hospital" and set as home.
- **Load test** (`python3 scripts/load-test.py`, now `scripts/load-test.sh`, 8 demo users × 2 threads, 240 s through `http://dev.hospital.local`):
  36,819 × 200 + 341,524 × 429 (gateway rate limiter, by design), 0 × 5xx, 0 connection errors. HPA: 1 → 3 within
  20 s (CPU 854 % of the 50m dev request), p95 of appointment-service 113 ms at the peak → 15 ms once 3 pods
  served it; after the load CPU 6 %, back to 1 pod after ~2 min (stabilization window 120 s).
- **Found and fixed:** the ResourceQuota (`limits.cpu` 12) was sized for one surge pod; a full `apply -k` rolls
  five Deployments at once and, with the HPA at 3, patient-service could not create its new pod ("exceeded
  quota", rollout past its deadline). Now 16 CPU / 10Gi (ADR 31). `kind-setup.sh` now waits for the API server
  after `colima start` (it failed with "Forbidden: unknown").

**Phase 11.1, no Python** (owner does not read Python): `scripts/e2e-check.py` and `scripts/load-test.py` replaced by
`scripts/e2e-check.sh` and `scripts/load-test.sh` (bash + curl + jq; parallel parts with background jobs and
`wait`). Jenkins never used the Python files (it runs only `smoke-test.sh`), so the Jenkinsfile is unchanged.
- `./scripts/e2e-check.sh http://dev.hospital.local`: **18/18** in 19 s (same checks as the Python version: flow
  13, race 3 × (1 × 201 + 9 × 409), 6 × 201 → one appointment, 200=20 / 429=20). Failure paths: unknown group →
  exit 2; prod down → "login priya failed: HTTP 503" and exit 1.
- `./scripts/load-test.sh http://dev.hospital.local 90 2`: ~1,250 req/s, 200=13,353, 429=98,969, **0 × 000**.
- **Found and fixed:** the first bash version got ~10,000 × status 000 after ~45 s. Cause (measured): every curl
  process closed its connection first, so Docker's port-80 proxy inside the Colima VM closed its leg to the Kind
  node first and kept those sockets in TIME_WAIT; TIME_WAIT in the VM hit ~32,760 within 24 s, the VM ran out of
  ephemeral ports (32768–60999) and new connections got "Empty reply from server" (host) / exit 56 (inside the
  VM). NGINX logged nothing (requests never reached it); conntrack was at 39k of 262k. Fix: `Connection: close`
  (server closes first): TIME_WAIT in the VM stayed ~500. The Python client had sent that header implicitly.

**Not verified yet:** Pushing to Docker Hub (`LOCAL_ONLY=false`) needs the owner's
`dockerhub` credential and has not run. No image has been pushed to Docker Hub yet (images are `hospital/<service>:local`; Compose: `IMAGE_REGISTRY`/`IMAGE_TAG` in `.env`; k8s: the
`images:` block in each overlay).

## Configuration reference

Profiles: `local` (default; H2 + seed), `test` (H2, no seed), `docker` (MySQL + Redis + seed, JSON logs),
`k8s` (MySQL + Redis, seed only if `FLYWAY_LOCATIONS` includes `classpath:db/seed`, JSON logs).

| Variable | Used by | Notes |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | all | `docker` or `k8s` |
| `DB_HOST`, `DB_PORT` (3306) | auth, patient, doctor, appointment | docker default host `mysql` |
| `DB_USERNAME`, `DB_PASSWORD` | auth, patient, doctor, appointment | one user per schema (Secret) |
| `REDIS_HOST`, `REDIS_PORT` (6379) | api-gateway, doctor-service | docker default host `redis` |
| `AUTH_SERVICE_URL` | gateway, patient, doctor, appointment | JWKS = `${AUTH_SERVICE_URL}/.well-known/jwks.json` |
| `PATIENT_SERVICE_URL`, `DOCTOR_SERVICE_URL` | gateway, appointment | e.g. `http://doctor-service:8083` |
| `APPOINTMENT_SERVICE_URL` | gateway | |
| `BOOTSTRAP_ADMIN_USERNAME`, `_EMAIL`, `_PASSWORD` | auth | first ADMIN when none exists; off if password empty (Secret `hospital-admin`, ADR 27) |
| `JWT_PRIVATE_KEY_LOCATION` | auth | PKCS#8 PEM; defaults `file:/run/secrets/jwt-private.pem` (docker), `file:/etc/hospital/jwt/private.pem` (k8s); **required** in docker/k8s |
| `FLYWAY_LOCATIONS` | auth, patient, doctor, appointment (k8s) | dev: `classpath:db/migration,classpath:db/seed`; prod: default (migrations only). appointment-service has no seed |
| `API_DOCS_ENABLED` | all | `false` in prod |
| `CORS_ALLOWED_ORIGINS` | gateway | comma-separated |
| `RATE_LIMIT_REPLENISH_RATE` (10), `RATE_LIMIT_BURST_CAPACITY` (20) | gateway | |

- Ports: gateway 8080, auth 8081, patient 8082, doctor 8083, appointment 8084.
- Probes: `/actuator/health/liveness`, `/actuator/health/readiness` (readiness includes the DB; never Redis or
  circuit breakers). Metrics: `/actuator/prometheus` (public, tag `application=<service>`).
- Graceful shutdown: `server.shutdown=graceful`, 20 s per phase → use `terminationGracePeriodSeconds` ≥ 30 and a
  short `preStop` sleep.
- MySQL schemas/users: `auth_db/auth_user`, `patient_db/patient_user`, `doctor_db/doctor_user`,
  `appointment_db/appointment_user`, each `GRANT ALL ON <schema>.*`. The init SQL used for the checks above:
  ```sql
  CREATE DATABASE auth_db;        CREATE USER 'auth_user'@'%'        IDENTIFIED BY '<pw>'; GRANT ALL ON auth_db.*        TO 'auth_user'@'%';
  CREATE DATABASE patient_db;     CREATE USER 'patient_user'@'%'     IDENTIFIED BY '<pw>'; GRANT ALL ON patient_db.*     TO 'patient_user'@'%';
  CREATE DATABASE doctor_db;      CREATE USER 'doctor_user'@'%'      IDENTIFIED BY '<pw>'; GRANT ALL ON doctor_db.*      TO 'doctor_user'@'%';
  CREATE DATABASE appointment_db; CREATE USER 'appointment_user'@'%' IDENTIFIED BY '<pw>'; GRANT ALL ON appointment_db.* TO 'appointment_user'@'%';
  ```
- JWT key: `openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt-private.pem` (never commit it;
  `*.pem` is git-ignored).
- Images worked with: `mysql:8.4` (8.4.13), `redis:7.4-alpine`, `eclipse-temurin:21-jdk` / `21-jre` (Ubuntu 26.04).
- Phase-7 files: `<service>/Dockerfile` (build context = repo root), `.dockerignore`, `docker-compose.yml`,
  `k8s/base/mysql/01-create-schemas.sh` (MySQL init, shared with k8s since phase 8; reads passwords from env), `.env.example`,
  `scripts/generate-dev-secrets.sh` (creates git-ignored `.env` and `secrets/jwt-private.pem`).
- Compose memory limit 512 MiB per service (heap = 75 %); doctor-service is closest to it (~408 MiB).
- Phase-8 files: `kind/kind-cluster.yaml`; `k8s/platform/{base,dev,prod}` (admin, once: namespace, quota,
  limitrange, jenkins-deployer RBAC + token); `k8s/base` (workloads, generated `hospital-config` + `mysql-init`
  ConfigMaps); `k8s/overlays/{dev,prod}`; `k8s/secrets.example.yaml`; scripts `kind-setup.sh`,
  `k8s-create-secrets.sh <ns>`, `k8s-deployer-kubeconfig.sh <file> [--internal]`, `e2e-check.sh [base-url] [group]`.
- Phase-9 files: `Jenkinsfile`; `jenkins/{Dockerfile,plugins.txt,casc.yaml,docker-compose.yml}`; scripts
  `jenkins-setup.sh [--offline]`, `sonarqube-setup.sh`, `smoke-test.sh <base-url> [host-header]`; `.trivyignore`.
  Git-ignored: `jenkins/secrets/` (jenkins-admin-password, jenkins-kubeconfig, sonarqube-token,
  sonarqube-admin-password; no trailing newlines) and `jenkins/.env` (DOCKER_GID, offline settings).
- Jenkins credentials: `kubeconfig-deployer`, `sonarqube-token` (from JCasC), `dockerhub` (add by hand: username +
  access token). Job parameters: RUN_SONAR (false), LOCAL_ONLY (true), DOCKERHUB_NAMESPACE. Image tag
  `<short-sha>-<build>`; Docker Hub repos `<namespace>/hospital-<service>`.
- URLs: Jenkins http://localhost:8090 (admin), SonarQube http://localhost:9000 (admin, password in jenkins/secrets).
- Phase-10 files: `monitoring/` (kustomization, `prometheus/prometheus.yml` + rbac + deployment,
  `kube-state-metrics/`, `grafana/` datasource, dashboard provider, `dashboards/hospital-overview.json` (generated
  once, edit the JSON directly), `ingress.yaml`), `scripts/monitoring-setup.sh`, `scripts/load-test.sh [base-url] [seconds] [workers-per-user]`.
  UIs: http://grafana.hospital.local (admin; password:
  `kubectl -n monitoring get secret grafana-admin -o jsonpath='{.data.password}' | base64 -d`) and
  http://prometheus.hospital.local; both hosts need `127.0.0.1` lines in `/etc/hosts` (owner, sudo).
  Free RAM: `kubectl -n monitoring scale deploy --all --replicas=0`.
- k8s resources: Spring services 100m/256Mi request (dev overlay: 50m), 1 CPU/512Mi limit; MySQL 200m/512Mi →
  2/1Gi, PVC 2Gi (prod 5Gi); Redis 50m/64Mi → 500m/128Mi. Hosts: prod `hospital.local`, dev `dev.hospital.local`.
- Scale an environment to 0 and back (appointment-service has no `replicas` field, and the HPA does nothing at 0,
  so `apply -k` alone leaves it at 0):
  `kubectl -n hospital-dev scale deploy --all --replicas=0 && kubectl -n hospital-dev scale sts mysql --replicas=0`;
  back: the same with `--replicas=1`.

## Open issues and known gaps

1. **Rule 2 race:** the patient-overlap check is check-then-insert. One patient booking two *different* doctors at
   the same instant could get both. (Rule 1, same slot, has no such gap.) Options: lock the patient's rows with
   `SELECT … FOR UPDATE` before the check, or a per-patient advisory lock.
2. **Idempotent replay** returns the appointment's current state, not a stored copy of the first response.
3. **Idempotency cleanup job** runs on every replica (harmless; ShedLock would dedupe).
4. **No refresh tokens / revocation**: a JWT is valid until it expires (60 min).
5. **No Testcontainers**: MySQL-specific behaviour is only checked manually / in Compose (ADR 19).
6. **Boot 3.5 is past free OSS support**: Trivy may flag CVEs; override versions in the parent POM (ADR 5).
7. (DONE 2026-12-01) The phase-11 guide is written: 39 files on the local branch `study-guide` (never pushed).
8. Gateway on macOS logs one harmless `MacOSDnsServerAddressStreamProvider` ERROR at startup (Netty native DNS
   resolver missing); does not occur on Linux (checked: zero ERROR lines in all five containers).
9. **Colima DNS is flaky right after the VM starts:** two pulls/builds failed with
   `lookup registry-1.docker.io on 192.168.5.1:53: no such host`; a retry worked and 20/20 lookups passed later.
   If Jenkins builds hit this, retry or start Colima with `--dns 1.1.1.1`.
10. This machine's `~/.docker/config.json` had `"credsStore": "desktop"` (Docker Desktop helper, not installed),
    which broke every pull; the line was removed (backup `config.json.bak`). Docker Hub login (phase 9) will store
    credentials in the file unless a credential helper is configured.
11. The project uses the user's existing Kind cluster `kind-cluster` (the user chose to reuse it, 2026-11-29);
    `kind/kind-cluster.yaml` describes the same shape for a fresh machine. The setup script added the label
    `ingress-ready=true` to its control-plane node and installed ingress-nginx and metrics-server into it.
12. **Host ports 80/443 (fixed 2026-11-29):** Colima's SSH port forwarder runs as the user, and Linux does not let
    unprivileged processes bind ports < 1024. The user ran `sudo sysctl -w net.ipv4.ip_unprivileged_port_start=80`
    and Colima was restarted: `http://127.0.0.1/` now reaches the Ingress (e2e 18/18 via port 80). Persisted in
    `/etc/sysctl.d/99-unprivileged-ports.conf`; `/etc/hosts` has `127.0.0.1 hospital.local dev.hospital.local`.
    `./scripts/e2e-check.sh http://dev.hospital.local flow` → 13/13 (no Host header needed).
13. **prod admin (fixed 2026-11-29, ADR 27):** auth-service creates the first ADMIN from the optional Secret
    `hospital-admin` (`scripts/k8s-create-secrets.sh` generates it; password:
    `kubectl -n hospital-prod get secret hospital-admin -o jsonpath='{.data.BOOTSTRAP_ADMIN_PASSWORD}' | base64 -d`).
    prod now holds a test department "Cardiology <timestamp>", one doctor `dr.prod<timestamp>`, two patients and
    one confirmed appointment from the check above. A phase-9 prod smoke test can create its own data the same way.
14. ingress-nginx is retired (final release v1.15.1, March 2026, no further security fixes); Gateway API is the
    successor (ADR 26).
15. HPA in dev reacts to JVM warm-up (seen again in phase 10 after every rollout; scales back after ~2 min): with the dev CPU request of 50m the 70 % target is 35m, which JIT/startup can
    exceed briefly (it scaled to 3 once right after the first install, then back). Prod uses 100m.
16. PDBs with 1 replica show "allowed disruptions 0": a `kubectl drain` waits until a second pod exists. Intended
    (documented in the manifest); use 2+ replicas on a real cluster.
17. jenkins-deployer has no delete right, so old generated ConfigMaps (`hospital-config-<hash>`) accumulate.
18. **Kind multi-node cluster after a Colima/Docker restart:** node containers came back with different IPs, the
    control-plane kubelet kept dialing the API server at its old IP (now worker2's), the node went NotReady and the
    Ingress stopped answering; the services crash-looped on DNS/MySQL. Repaired by pointing the kubelet at
    `https://kind-cluster-control-plane:6443` (backup `kubelet.conf.bak` in the node); `scripts/kind-setup.sh` now
    does this idempotently. After any Colima restart: run the script, then
    `kubectl -n hospital-dev rollout restart deploy` to skip the crash-loop back-off.
19. **RAM with SonarQube:** dev + Jenkins + SonarQube left ~1.5 GB free in the 8 GB VM; build 5's dev deploy took
    250 s (probe timeouts, one restart) instead of ~60 s. Run SonarQube only when needed and stop it afterwards
    (`docker compose -f jenkins/docker-compose.yml stop sonarqube`); keep prod at 0 during SonarQube runs.
20. **Jenkins → GitHub needs a token (done 2026-11-29, build 7 green from GitHub):** the repository is private (anonymous API → 404), so build 6 (first run from
    GitHub, after switching off offline mode) failed at checkout: "Authentication failed". Jenkins now has an
    optional credential `github` read from `jenkins/secrets/github-token`; the owner creates a fine-grained PAT
    (only this repository, Contents: read-only), writes it with
    `read -rs T && printf %s "$T" > jenkins/secrets/github-token && unset T`, and re-runs
    `./scripts/jenkins-setup.sh`, which then sets `GITHUB_CREDENTIALS_ID=github`. Until then: `--offline` mode
    (builds the committed working copy; `pollSCM` then builds every local commit).
21. **(FIXED 2026-11-30, ADR 32: 503 + Retry-After ProblemDetail via `UnavailableBackendExceptionHandler`)** The gateway answered **500** (not 502/503 ProblemDetail) when a route's backend is unreachable (seen again in
    phase 11: login during an auth-service outage, see 24) (seen in the
    rollback test: login with auth-service on a wrong port). Worth a gateway error handler later.
22. Docker Hub push path (`LOCAL_ONLY=false`) is written but untested (needs the owner's token).
24. **(FIXED 2026-11-30, ADR 32)** **auth-service outage = full API outage after ~5 min, answered as 500** (measured 2026-11-30 while documenting,
    phase 11): with auth-service scaled to 0 and a token issued before, `patients/me` and `appointments` stayed 200
    for ~4 min, then 500; `doctors/1` was 500 from the first minute; login 500 throughout. Cause: the four Spring
    MVC services build `NimbusJwtDecoder.withJwkSetUri(...)` with Spring's default JWK-set cache (5 min); after
    expiry the refetch gets "Connection refused", the decoder throws `AuthenticationServiceException`, which
    Spring Security rethrows (server-side failure, not a 401) → servlet error → generic 500 (no ProblemDetail).
    The gateway's reactive decoder kept its keys; its only 500s were the logins (issue 21). Not fixed yet (owner
    to decide): (a) give each decoder a longer-lived cache (`JwkSetUriJwtDecoderBuilder.cache(Cache)`) so valid
    tokens keep working until they expire (60 min) during an auth outage; (b) map
    `AuthenticationServiceException` to 503 + `Retry-After`; (c) issue 21 for the gateway (503 for unreachable
    routes). **Owner chose "fix it now"; all three done.** Re-measured in dev with the same test (auth-service at 0
    for 7 min, caches warmed first): `patients/me`, `appointments`, `doctors/1` **200 at +1/+3/+5/+7 min**; login
    **503** + `Retry-After: 10` ProblemDetail (`instance` /api/auth/login, correlation ID kept); login 200 after
    auth-service returned. 28 new tests (key cache, rotation, 503 vs 401, gateway unreachable route and
    unreachable JWKS); with the fix removed the cache test fails and the 503 test errors with the original
    `AuthenticationServiceException`. Remaining trade-offs in ADR 32 (unknown `kid` empties the cache; a pod
    started during an auth outage has no keys and answers 503).
25. **(FIXED 2026-11-30, verified in dev: `size=500`/`5000` → 100 rows)** `max-page-size: 100` was silently ignored in patient-, doctor- and
    appointment-service (found while documenting A04: `size=500` returned 500 rows, `size=5000` was cut at Spring's
    default 2000). Cause: `@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)` in `WebConfig` registers
    its own pageable resolver, so Spring Boot's auto-configuration (which reads `spring.data.web.pageable.*`)
    backs off. Fix: `WebConfig` deleted, `spring.data.web.pageable.serialization-mode: via-dto` set in each
    `application.yml` (same JSON shape); test `ApiConventionsTest.pageSizeIsCappedAt100AndThePageShapeIsStable`.
26. **(FIXED 2026-11-30, verified in dev: malformed JSON → `.../problems/bad-request`, DELETE on a GET-only path → `.../problems/method-not-allowed`)** Errors raised by Spring itself (unreadable JSON, wrong method, wrong
    content type) had `"type":"about:blank"` instead of `https://hospital.local/problems/...`. Fix in each
    `GlobalExceptionHandler.createResponseEntity` (auth, patient, doctor, appointment): about:blank becomes
    `.../problems/<reason-phrase-slug>` (e.g. `bad-request`, `method-not-allowed`); tests `ApiConventionsTest`.
    `./mvnw clean verify`: 235 tests green.
27. The gateway's **429 has an empty body** (Spring Cloud Gateway `RequestRateLimiter` default) and no
    `Retry-After`, unlike every other error (ProblemDetail). Found while documenting A04 (30 parallel requests:
    20 × 200, 10 × 429 with `X-RateLimit-*` headers, `Content-Length: 0`). Not fixed; clients still get status +
    headers. Fix if wanted: a small gateway filter/handler that writes the ProblemDetail and `Retry-After: 1`.
28. **Anonymous rate-limit bucket is shared on this laptop:** the gateway keys anonymous calls (login, register) by
    the last `X-Forwarded-For` entry, which here is `172.18.0.1` (Docker network gateway): the client address is lost
    at Docker's port mapping before NGINX sees it, so all anonymous clients share one 10/s bucket (Redis key
    `request_rate_limiter.{auth-service.ip:172.18.0.1}.tokens`). Environment-specific; behind a cloud load balancer
    that preserves the client IP (or proxy protocol / `use-forwarded-headers` on ingress-nginx) it is per client.
    Found while documenting A06; not changed.
29. **A MySQL restart reaches clients as 500, not 503** (measured while documenting A08: `kubectl delete pod mysql-0`
    with a probe every 0.5 s → 4 × 500, 1 timeout, 200 again after ~11 s; no data lost, no service restarted). The
    services' readiness (period 5 s × 3 failures) is slower than MySQL's restart, so pods stay in the Service, and
    `GlobalExceptionHandler` has no mapping for "database unreachable" (`CannotCreateTransactionException`,
    `DataAccessResourceFailureException`), so the catch-all answers 500. Fix if wanted: map those to 503 +
    `Retry-After` like other unavailable dependencies (ADR 14). Not fixed.
30. **`/actuator/prometheus` of the gateway is public through the Ingress** (found while documenting A09:
    `curl http://dev.hospital.local/actuator/prometheus` → 200, ~1,800 metric lines: routes, JVM, pools, versions).
    It is `permitAll` in `GatewaySecurityConfig` so Prometheus can scrape it, but the Ingress forwards every path.
    `/actuator/metrics` and `/env` are 401. Fix if wanted: an Ingress rule/annotation that blocks `/actuator/**`
    except health from outside (Prometheus scrapes pods directly inside the cluster, so it does not need the
    Ingress). Not fixed.
31. **Cache hit/miss metrics always read 0** (found while documenting A10): doctor-service exports
    `cache_gets_total{result=hit|miss}` for the four caches, but the Redis cache manager does not record statistics
    unless `spring.cache.redis.enable-statistics: true`, so after three `GET /api/doctors/1` calls (200, served from
    Redis) the counters stay `0.0`. The dashboard has no cache panel, so nothing shows wrong numbers today. Fix if
    wanted: set the property in doctor-service `application.yml` and add a hit-ratio panel. Not fixed.
32. **New SonarQube findings since the phase-9 review** (found while documenting B14, analysis of `main` on a
    throwaway SonarQube 26.11, 2026-12-01): 4 × `java:S5850` (regex `(^-|-$)` in the four `GlobalExceptionHandler.slug()`
    methods added by the issue 25/26 fix), 1 × `java:S8786` (super-linear regex in `PatientFlowIntegrationTest.idOf`,
    test code), 1 × `java:S1845` (`PatientRequest.PHONE` vs `phone`). Reliability rating D (4.0) because of them; the
    first-analysis quality gate is still OK (it judges new code only). Verified fix, not applied: replacing the second
    `replaceAll` with `StringUtils.trimLeadingCharacter/trimTrailingCharacter` closes the 4 S5850 (a regex `^-+`/`-+$`
    instead traded them for 4 × S8786 and turned the gate red); `./mvnw clean verify` green, gate OK, bugs 6 -> 2.
33. **The Jenkinsfile cannot tell "vulnerable" from "Trivy failed"** (found while documenting B15): the Trivy stage
    treats exit code 1 as "CRITICAL findings" (`--exit-code 1`), but Trivy also exits 1 on its own fatal errors
    (measured: `--timeout 1s` -> 1, a missing image -> 1; a first run with the default 5 min timeout died while
    downloading the Java DB). Such a failure is reported as "vulnerable" and then `cat trivy-<svc>.txt` fails on a
    missing report, hiding the real error. Fix if wanted: `--exit-code 3` and treat 3 as vulnerable, anything else
    non-zero as "could not scan". Not fixed.
34. **HIGH CVEs pass the pipeline unnoticed** (B15): the gate is CRITICAL-only. `auth-service:local` has 5 HIGH
    (CVSS 7.5) in jackson-core/-databind 2.21.4, fixed in 2.21.7. Verified in a throwaway worktree:
    `<jackson-bom.version>2.21.7</jackson-bom.version>` in the parent POM -> 0 HIGH/CRITICAL in the rebuilt image,
    `./mvnw clean verify` green. Not applied (owner decides); consider a non-blocking HIGH report in the pipeline.
23. **Load generators through Kind's port mapping:** a client that opens a new connection per request and closes it
    first exhausts the Colima VM's ephemeral ports via Docker's port proxy (TIME_WAIT); symptoms: status 000 /
    "Empty reply from server" after ~25–45 s at ~1,000 new connections/s, nothing in the NGINX logs. Use
    `Connection: close` or keep-alive (phase 11.1 finding, fixed in `scripts/load-test.sh`).

## Lessons from the Mac checks (useful on Linux too)

- Colima only shares `$HOME` with its VM: a bind mount from `/tmp` arrives as an empty directory (MySQL init
  script "is a directory"). On Linux Docker Engine this does not apply, but keep compose files' mounts inside the repo.
- Spring Boot `@WebMvcTest`/`@DataJpaTest` slices need `@ActiveProfiles("test")`, because `spring.profiles.default=local`.
- `@SpringBootTest(RANDOM_PORT)` in the gateway must not use `@AutoConfigureWebTestClient` (mock binding has no host;
  CORS calls the origin malformed).
- Re-stubbing a Mockito mock that already has an answer: use `doThrow(...).when(mock).call(...)`.
- **Never put a token in a git URL on the Linux machine** (`git ls-remote https://user:TOKEN@github.com/...`):
  git's `credential.helper=store` saves every credential that works into `~/.git-credentials`. On 2026-11-29 this
  replaced the owner's push token with the read-only Jenkins token (push → 403 "Write access to repository not
  granted"); fixed by `git credential reject` for github.com and logging in again. Test a token with
  `curl -H "Authorization: Bearer …" https://api.github.com/repos/<owner>/<repo>` instead.

## State when the session stopped (2026-12-01, phase 11.2 done)

- Git: `main` pushed (`e6c8f80` + this update). The learning guide is on the LOCAL branch `study-guide` (never push
  it, owner's decision): `docs/README.md` (index + 10-day plan), `docs/system-design/` A01–A11, `docs/build/` B01–B20,
  `docs/interview/` C01–C08, one `docs:` commit per file; `docs/PHASE-11-REQUIREMENTS.md` there holds the full brief.
  `study-guide` merges `main` regularly (it contains every PROGRESS update).
- Every Track B output was captured on this machine. Experiments used throwaway copies (namespace `hospital-manual`,
  Jenkins on :8091, SonarQube on :9091, git worktrees), all deleted afterwards; dev matches Git (`kubectl diff -k` →
  exit 0), smoke test and `e2e-check.sh` (18/18) pass, `./mvnw clean verify` green (235 tests).
- Not captured yet (filled in during 11.3): `kind create cluster` and the ingress/metrics-server install output
  (B08), the full-teardown outputs (B20 §4).
- Found while documenting, recorded above, **not fixed** (owner decides): issues 27–31, 32 (SonarQube S5850 ×4 in
  `slug()`; fix with `StringUtils` verified in a worktree), 33 (Trivy exit code 1 = findings or error; proposal
  `--exit-code 3`), 34 (5 HIGH Jackson CVEs; bump to 2.21.7 verified: 0 findings, tests green).
- Environment: Colima running; Kind `kind-cluster` with hospital-dev on `:local` images (now built from current
  `main`), hospital-prod at 0, monitoring running; Jenkins/SonarQube (`hospital-ci`) stopped, volumes kept.
  On 2026-12-01 `~/.m2/repository` had been emptied (rebuilt online since); Colima had been stopped once.
- PDF copies of the guide (2026-12-01): all 42 `docs/**/*.md` files of `study-guide` as A4 PDFs in
  `/home/puchku/intelli_j_projects/hospital-study-guide-pdf/` (outside the repo, same folder layout; `.md` links point
  to the `.pdf` files). Made with Brave headless + marked + Mermaid 11; wide diagrams get a landscape page, wide
  left-to-right flowcharts are drawn top-to-bottom (PDF only). The `.md` files were not changed. The PDFs do not
  update themselves: re-convert after editing the guide (the converter script lived in a temp folder and is gone).
- Known guide bug: A02 §2's big `sequenceDiagram` contains `;` (`BEGIN; INSERT …; COMMIT`), which Mermaid reads as
  a statement separator, so the diagram shows an error in Markdown viewers (fixed in the PDF only, by encoding `;` as
  `#59;`). Fix on `study-guide` if wanted: replace `;` in that diagram's message texts with `,` or `#59;`.
- At 2026-12-01 ~04:00 Colima is **stopped** (stopped during a session break). Bring it back: `colima start`, then
  `./scripts/kind-setup.sh`, then wait (~3 min) or `kubectl -n hospital-dev rollout restart deploy` (B20 §3).

## Next steps

1. **11.3 — prove the guide works (owner wants to understand it before deciding):** tear down the Kind cluster
   (deletes dev/prod data), Compose stack, Jenkins/SonarQube/monitoring containers **and their volumes**, local
   images; rebuild by following Track B literally without `scripts/`; fix every step whose output differs; write
   click paths + CLI checks for UI steps; run every C06 drill; report verified docs, UI steps for the owner, and any
   code/config changes. Ask the owner again right before the teardown (memory note: keep data until the project ends).
2. **11.4 — finish:** PROGRESS + README links, push `main` only, summary, "15 things to master", self-practice
   checklist.
3. Owner decisions pending: apply the fixes for issues 32/33/34 (and 27/29/30/31) on `main`?
