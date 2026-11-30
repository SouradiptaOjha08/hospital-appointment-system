# 12 — Design decisions (ADRs)

Each record follows the same shape: **context → decision → alternatives rejected → consequences**.
Records 1–21 were written during phases 1–6 while the code was being built. Phase 11 adds the guide
sections required for every doc (prerequisites, steps, common errors, cleanup, interview questions)
and the Kubernetes/Jenkins records.

| # | Decision | Phase |
|---|---|---|
| 1 | [H2 for local/test, MySQL 8 for docker/k8s](#1-h2-for-localtest-mysql-8-for-dockerk8s) | 2 |
| 2 | [No Eureka, no Config Server](#2-no-eureka-no-config-server) | 2 |
| 3 | [Database per service = one schema per service in one MySQL](#3-database-per-service--one-schema-per-service-in-one-mysql) | 2 |
| 4 | [No shared library between services](#4-no-shared-library-between-services) | 2 |
| 5 | [Spring Boot 3.5 instead of 4.x](#5-spring-boot-35-instead-of-4x) | 1 |
| 6 | [RS256 + JWKS issued by our own auth-service](#6-rs256--jwks-issued-by-our-own-auth-service) | 3 |
| 7 | [Gateway authenticates, services authorize](#7-gateway-authenticates-services-authorize) | 3 |
| 8 | [Reactive gateway with a Redis rate limiter that fails open](#8-reactive-gateway-with-a-redis-rate-limiter-that-fails-open) | 3 |
| 9 | [Double booking: unique index with a nullable column + @Version](#9-double-booking-unique-index-with-a-nullable-column--version) | 5 |
| 10 | [Idempotency keys in the database, claimed first](#10-idempotency-keys-in-the-database-claimed-first) | 5 |
| 11 | [No remote calls inside a database transaction](#11-no-remote-calls-inside-a-database-transaction) | 5 |
| 12 | [OpenFeign instead of RestClient](#12-openfeign-instead-of-restclient) | 5 |
| 13 | [Resilience4j: Retry(CircuitBreaker(call)), fallback on Retry](#13-resilience4j-retrycircuitbreakercall-fallback-on-retry) | 5 |
| 14 | [HTTP status policy: 400 / 409 / 422 / 503 + a `code`](#14-http-status-policy-400--409--422--503--a-code) | 4–5 |
| 15 | [What is cached, and how](#15-what-is-cached-and-how) | 4 |
| 16 | [Time: hospital-local wall clock, UTC instants, direct java.time binding](#16-time-hospital-local-wall-clock-utc-instants-direct-javatime-binding) | 4 |
| 17 | [Seed data as repeatable Flyway migrations](#17-seed-data-as-repeatable-flyway-migrations) | 3 |
| 18 | [Copy user ids into appointments (denormalisation)](#18-copy-user-ids-into-appointments-denormalisation) | 5 |
| 19 | [Tests without Testcontainers](#19-tests-without-testcontainers) | 1 |
| 20 | [Structured JSON logs with Spring Boot's built-in support](#20-structured-json-logs-with-spring-boots-built-in-support) | 2 |
| 21 | [Kustomize instead of Helm](#21-kustomize-instead-of-helm) | 1 (applied in 8) |

---

## 1. H2 for local/test, MySQL 8 for docker/k8s
**Context.** Development happens on an 8 GB Mac; Kubernetes runs on a separate Linux box. Data must survive pod restarts and be shared by replicas.
**Decision.** Profiles `local` and `test` use in-memory H2 in `MODE=MySQL`; `docker` and `k8s` use MySQL 8.4. Flyway SQL is written to run on both.
**Rejected.** MySQL everywhere (needs Docker on the laptop for every test run); H2 everywhere (data lost on restart, every replica would have its own database).
**Consequences.** Tests are fast and need nothing installed. The risk is behaviour that differs between H2 and MySQL. That risk was real: see ADR 16, found by running the `docker` profile against MySQL in a container before handover. MySQL-only behaviour is checked again in phase 7.

## 2. No Eureka, no Config Server
**Context.** Services need each other's addresses and per-environment configuration.
**Decision.** Addresses come from environment variables: `localhost:808x` locally, Compose service names in Docker, Kubernetes Service DNS (`http://doctor-service:8083`) in the cluster. Configuration comes from `application-<profile>.yml` + ConfigMaps/Secrets.
**Rejected.** Netflix Eureka (Kubernetes already does service discovery and load-balancing through Services); Spring Cloud Config Server (ConfigMaps and Secrets already version and inject config).
**Consequences.** Two fewer servers to run, secure and keep alive. Outside Kubernetes a service move needs an env-var change.

## 3. Database per service = one schema per service in one MySQL
**Context.** Each service must own its data; a laptop cannot run four MySQL servers comfortably.
**Decision.** One MySQL instance with schemas `auth_db`, `patient_db`, `doctor_db`, `appointment_db` and one user per schema with rights only on its own schema. No cross-schema queries or foreign keys; ids from other services are plain columns.
**Rejected.** One MySQL per service (true isolation of load and failure, ~400 MB RAM each); one shared schema (services would couple through tables).
**Consequences.** A MySQL outage stops every service (shared failure domain). Ownership is still enforced by credentials. Moving a schema to its own server later needs only a new `DB_HOST`.

## 4. No shared library between services
**Context.** Each service needs the same plumbing: security config, ProblemDetail handler, correlation filter, audit base entity.
**Decision.** Each service has its own copy (about 10 small classes) and its own DTOs for the other services' data (e.g. `PatientSummary` in appointment-service).
**Rejected.** A `common` Maven module: every change would force all services to rebuild and redeploy together (a distributed monolith), and shared DTOs couple release cycles.
**Consequences.** Some duplication; a fix to the plumbing must be applied five times (the classes are identical, so this is a mechanical change). Each service reads only the fields it needs and ignores the rest (tolerant reader), so others can add fields freely.

## 5. Spring Boot 3.5 instead of 4.x
**Context.** In November 2026 both lines exist: Boot 3.5.16 (latest 3.x patch; free OSS support ended mid-2026) and Boot 4.2.0.
**Decision.** Boot 3.5.16 + Spring Cloud 2025.0.3 + springdoc 2.10.1, all checked as compatible on Maven Central.
**Rejected.** Boot 4.2 + Spring Cloud 2026.0: current and supported, but brings Jackson 3 (new packages), Spring Security 7, split starters, springdoc 3 and `resilience4j-spring-boot4`: more new APIs to explain, fewer interviewers who know them.
**Consequences.** Trivy (phase 9) may report CVEs in 3.5-era libraries; fix by overriding dependency versions in the parent POM. **Upgrade path to 4.x:** bump parent and BOMs; swap `com.fasterxml.jackson` imports for `tools.jackson` where Jackson is used directly; use the new starter names (e.g. `spring-boot-starter-webmvc`); move to springdoc 3 and `resilience4j-spring-boot4`; re-run the full test suite (it pins behaviour well: 187 tests).

## 6. RS256 + JWKS issued by our own auth-service
**Context.** Five services must trust the same login.
**Decision.** auth-service signs tokens with an RSA private key (`NimbusJwtEncoder`) and publishes the public key at `/.well-known/jwks.json`. Every other component verifies with that public key; `kid` in the header allows key rotation. The key is loaded from one PKCS#8 PEM file (public key derived from it); `local`/`test` generate a temporary key; `docker`/`k8s` refuse to start without a configured key so all replicas sign with the same one.
**Rejected.** HS256 with a shared secret (every service could also *forge* tokens; secret must be copied everywhere); Spring Authorization Server / Keycloak (full OAuth2 server: right for third-party clients and SSO, overkill for first-party password login).
**Consequences.** No refresh tokens or revocation list: a token stays valid until it expires (60 min). Known gap.

## 7. Gateway authenticates, services authorize
**Decision.** The gateway rejects missing/expired/forged tokens (and so can rate-limit per user). Each service validates the token again and applies role and ownership rules next to the business code (`@PreAuthorize`, `CurrentUser`, `@doctorSecurity.isSelf`). Service-to-service calls relay the caller's token (Feign interceptor).
**Rejected.** Authorization only at the gateway (a pod reached inside the cluster would trust anything; role rules far from the code they protect); a service account token for internal calls (downstream would lose the caller's identity and its own ownership checks).
**Consequences.** Token validation runs twice per request (cheap: cached JWKS, a signature check).

## 8. Reactive gateway with a Redis rate limiter that fails open
**Decision.** Spring Cloud Gateway on WebFlux (`spring-cloud-starter-gateway-server-webflux`), because `RequestRateLimiter` + `RedisRateLimiter` exist only there. Token bucket: 10 requests/s, burst 20, per route and per caller. The key is `user:<id>` when logged in, else `ip:<last X-Forwarded-For entry>` (the one the ingress appended; earlier entries are client-supplied). On in docker/k8s, off locally (no Redis on the Mac).
**Rejected.** The servlet "server-webmvc" gateway (no Redis limiter); an in-memory limiter (each replica would count separately).
**Consequences.** If Redis is down, requests pass (`X-RateLimit-Remaining: -1`): availability over protection. Verified with Redis: 40 parallel requests → 28 × 200, 12 × 429.

## 9. Double booking: unique index with a nullable column + @Version
**Context.** Two patients (on two pods) may book the same slot at the same millisecond. The spec asks for a unique constraint on (doctor_id, slot_start) plus `@Version`.
**Decision.** Unique index on **(doctor_id, slot_start, active_slot)**. `active_slot` is `TRUE` while the appointment holds the slot and `NULL` once cancelled. Unique indexes ignore NULLs (MySQL and H2), so any number of cancelled rows may share a slot but only one live row can exist. `@Version` on every entity protects updates (e.g. the doctor confirms while the patient cancels: the second write fails with 409 instead of overwriting).
**Rejected.** The literal (doctor_id, slot_start) index: a cancelled or rescheduled slot could never be booked again. A Redis/distributed lock: extra moving part, lease expiry edge cases, and the database must still be the final guard. `SELECT … FOR UPDATE`: there is no row to lock before the first booking exists. Application-level "check then insert": races.
**Consequences.** The guarantee holds across any number of replicas, enforced by MySQL. Verified on MySQL 8.4 through the gateway: three rounds of 10 parallel patients → 1 × 201, 9 × 409 each. The *patient overlap* rule (no two appointments at once across different doctors) cannot be a unique index and is check-then-insert: a known small race, see PROGRESS.md.

## 10. Idempotency keys in the database, claimed first
**Decision.** `POST /api/appointments` accepts `Idempotency-Key`. Table `idempotency_keys` is unique on (key, user_id), so each user has their own key space. The booking transaction inserts the key row **before** the appointment. A concurrent retry blocks on that unique index until the first commits, then fails, and replays the committed result in a new transaction. Same key + different body → 422. Keys older than 24 h are deleted hourly. A replay returns 201 with `Idempotent-Replayed: true`.
**Rejected.** Keys in Redis (not in the same transaction as the booking: a crash between the two writes breaks the guarantee); claiming the key after the appointment insert (the concurrent retry would hit the slot index and get a misleading 409).
**Consequences.** Verified on MySQL: 6 simultaneous retries → 6 × 201, 1 appointment, 1 key row. Replay returns the appointment's *current* state, not a stored copy of the first response. The cleanup job runs on every replica (harmless; ShedLock would avoid duplicate work).

## 11. No remote calls inside a database transaction
**Decision.** `BookingService` (not transactional) makes all Feign calls first (patient, doctor, slot validation), then `AppointmentWriter` runs one short transaction (claim key, overlap check, insert).
**Rejected.** One big `@Transactional` method: each slow downstream call would hold a pooled DB connection for up to the read timeout (3 s), so a slow doctor-service could drain the connection pool and take this service down.
**Consequences.** The slot could be validated, then the doctor's schedule change, before our insert. The window is milliseconds and the outcome (a booking that was valid a moment ago) is acceptable.

## 12. OpenFeign instead of RestClient
**Decision.** Spring Cloud OpenFeign interfaces (`PatientClient`, `DoctorClient`) with a custom `ErrorDecoder` and a `RequestInterceptor` for token and correlation-ID relay.
**Rejected.** `RestClient` + `@HttpExchange` (Spring's own declarative client; the modern choice and fewer dependencies, but the spec fixes OpenFeign and it is what most Spring Cloud codebases in interviews use).
**Consequences.** Moving to `@HttpExchange` later is mechanical: same annotations on an interface, register with `HttpServiceProxyFactory`.

## 13. Resilience4j: Retry(CircuitBreaker(call)), fallback on Retry
**Decision.** Annotations on `PatientDirectory` / `DoctorDirectory`: `@Retry` (outer) and `@CircuitBreaker` (inner), one breaker per downstream service. Feign timeouts: connect 2 s, read 3 s. 5xx and I/O errors are retried once and counted by the breaker; 4xx are neither (`ignore-exceptions`). The fallback is on `@Retry` so it runs after retries are exhausted or immediately when the circuit is open. Result: 503 + `Retry-After: 10`. Breaker state is in `/actuator/health` and Prometheus, **not** in readiness.
**Rejected.** Fallback on `@CircuitBreaker` (it would swallow the first failure before Retry sees it); counting 4xx as failures (a client sending bad ids would open the circuit for everyone); breakers in readiness (one sick dependency would pull this service out of the load balancer too).
**Consequences.** Verified: with patient-service stopped, bookings get 503 at once once the breaker opens, readiness stays UP, and bookings recover by themselves after the open window.

## 14. HTTP status policy: 400 / 409 / 422 / 503 + a `code`
**Decision.** All errors are RFC 7807 `ProblemDetail` (`type`, `title`, `status`, `detail`, `instance`, `correlationId`) and, for business errors, a machine-readable `code`.
- **400**: malformed request (bad JSON, failed bean validation, bad query parameter).
- **409**: conflicts with the current state of data: `SLOT_ALREADY_BOOKED`, `PATIENT_HAS_OVERLAPPING_APPOINTMENT`, `INVALID_STATUS_TRANSITION`, concurrent modification.
- **422**: well-formed but breaks a business rule: `SLOT_IN_PAST`, `SLOT_TOO_FAR_AHEAD`, `SLOT_NOT_AVAILABLE`, `CANCELLATION_WINDOW_PASSED`, `IDEMPOTENCY_KEY_REUSED`, `PATIENT_PROFILE_REQUIRED`, `APPOINTMENT_NOT_STARTED`.
- **503**: a dependency is unavailable (with `Retry-After`).

**Rejected.** 400 for everything (client cannot tell "fix your input" from "slot gone, pick another").

## 15. What is cached, and how
**Decision.** doctor-service caches departments, a department's active doctors, a single doctor, and **a doctor's slots for a date**. Slots come only from the schedule (not from bookings), so they change only when the schedule, leave or slot length changes, and every such write evicts them. Bookings are subtracted live by appointment-service. Redis in docker/k8s, an in-memory map locally. Values are stored as JSON with a fixed type per cache (no class names inside, readable in `redis-cli`); evictions are transaction-aware (applied after commit); TTLs (10 min–1 h) are only a safety net; Redis errors are logged and the request falls back to MySQL.
**Rejected.** Caching paged doctor search (one entry per filter/page/sort combination, poor hit rate, hard eviction); caching availability including bookings (would need eviction on every booking in another service); JDK serialisation (binary, class-version coupling).
**Consequences.** Verified with real Redis: keys `doctor-service:slots::1:2026-11-30`, eviction on adding leave, requests still 200 with Redis stopped.

## 16. Time: hospital-local wall clock, UTC instants, direct java.time binding
**Context.** Slots and working hours are hospital wall-clock times (Asia/Kolkata); audit timestamps are instants. Containers usually run in UTC.
**Decision.** `LocalDate`/`LocalTime`/`LocalDateTime` for wall-clock values, `Instant` (stored as UTC `DATETIME(6)`) for audit columns. "Now" comes from an injected `Clock` in the hospital zone. Hibernate: `jdbc.time_zone=UTC`, `preferred_instant_jdbc_type=TIMESTAMP` and **`java_time_use_direct_jdbc=true`**. Tests always run with `-Duser.timezone=Asia/Kolkata`.
**Why the last two.** With only `jdbc.time_zone=UTC`, a MySQL `TIME '09:00'` was read as **14:30** on a JVM in IST (shifted through `java.sql.Time` and the UTC calendar). H2 tests did not catch it because writes and reads shifted alike; it was found by running against MySQL. Regression test: `TimeColumnMappingTest`. Running tests in a non-UTC zone makes this class of bug visible on UTC build servers.
**Rejected.** Storing everything as UTC `Instant` (a doctor's "09:00 every Monday" is a wall-clock concept, and DST-free IST would hide but not fix the modelling error).

## 17. Seed data as repeatable Flyway migrations
**Decision.** Demo data lives in `db/seed/R__*.sql` with `INSERT IGNORE` and fixed ids (users 1–8, patients 1–2, doctors 1–5 with `user_id` 4–8), loaded only when `db/seed` is in `spring.flyway.locations` (local, docker, k8s-dev via `FLYWAY_LOCATIONS`). Never in tests or prod.
**Rejected.** Versioned seed migrations (`V100__seed.sql`): a later `V3` would be "out of order" in databases that already ran V100. `data.sql`: runs on every start and is not tracked.
**Consequences.** Seeds are re-applied only if the file changes, and `INSERT IGNORE` makes that harmless.

## 18. Copy user ids into appointments (denormalisation)
**Decision.** `appointments` stores `patient_user_id` and `doctor_user_id` next to `patient_id`/`doctor_id`.
**Rejected.** Calling patient-service/doctor-service on every "my appointments" request to map the token's user id to a patient/doctor id.
**Consequences.** Lists and ownership checks are local queries. If a doctor's login were re-linked to another doctor record, old appointments keep the old user id (rare; acceptable).

## 19. Tests without Testcontainers
**Decision.** All automated tests run on H2 and in-process stubs (Reactor Netty in the gateway, JDK `HttpServer` for Feign). MySQL and Redis behaviour is verified manually in containers and again in phase 7 (Compose) and phase 9 (pipeline).
**Rejected.** Testcontainers: not in the agreed stack, and it needs Docker on every machine that runs `./mvnw verify` (the Mac was meant to stay Docker-free).
**Consequences.** `./mvnw verify` runs anywhere with only a JDK. A MySQL-only bug can pass CI (it happened once: ADR 16). Adding a Testcontainers MySQL test in phase 9 is a reasonable follow-up.

## 20. Structured JSON logs with Spring Boot's built-in support
**Decision.** `logging.structured.format.console=logstash` in docker/k8s (one JSON object per line, MDC included); plain text with `[correlationId]` locally. The gateway creates or accepts `X-Correlation-Id` (validated: `[A-Za-z0-9-]{1,64}`), services put it in the MDC, Feign forwards it.
**Rejected.** `logstash-logback-encoder` (an extra dependency that Boot 3.4+ no longer needs).
**Also.** appointment-service silences Hibernate's `SqlExceptionHelper` because expected unique-index conflicts (slot taken, idempotency race) would otherwise be logged as ERROR on every busy slot; the service logs those outcomes at INFO and genuine SQL errors still reach the global handler at ERROR.

## 21. Kustomize instead of Helm
**Decision.** `k8s/base` + `overlays/dev` + `overlays/prod` (phase 8).
**Rejected.** Helm: templates and values add a language to learn and debug; we deploy one app to two environments, which is exactly what overlays express. A Helm chart is an optional extra the spec lists for later.

## 22. Redis timeouts of 500 ms (fail fast, then fail open)
**Decision.** `spring.data.redis.timeout` and `connect-timeout` = 500 ms in api-gateway and doctor-service. Without Redis the rate limiter lets requests through and the doctor cache falls back to MySQL, each after at most 500 ms.
**Why.** Found in phase 7: with the Redis container stopped, Lettuce keeps commands queued while it reconnects and only fails them after its default 60 s timeout, so every request through the gateway ended in a 504. On the Mac this had not shown up because Redis was a host port and the failure was an immediate "connection refused". The same happens in Kubernetes when the Redis pod is gone.
**Rejected.** `disconnectedBehavior=REJECT_COMMANDS` via a `LettuceClientConfigurationBuilderCustomizer` (fails instantly, but is custom code in two services for a few hundred milliseconds); a circuit breaker around Redis (more moving parts than a timeout).

## 23. Container images
**Decision.** One multi-stage Dockerfile per service, built from the repository root: `eclipse-temurin:21-jdk` runs `./mvnw -pl <module> -am package -DskipTests` with a BuildKit cache mount for `~/.m2` (`sharing=locked`, so parallel builds take turns), then `jarmode=tools extract --layers --launcher`; the runtime stage is `eclipse-temurin:21-jre` with the four Boot layers copied least-changed first, a fixed non-root user (uid 10001, so Kubernetes can check `runAsNonRoot`), and `-XX:MaxRAMPercentage=75`. Result: ~170–200 MB per image, of which the application layer is ~0.5 MB, so a code change re-pushes under 1 MB.
**Also.** `unzip` is installed in the build stage: without it the Maven wrapper silently downloads the `.tar.gz` distribution, whose checksum does not match the pinned `.zip` SHA-256, and the build fails. Tests are not run in the image build: CI runs `./mvnw clean verify` once before building.
**Compose.** Only the gateway publishes a port; passwords come from a git-ignored `.env` (`scripts/generate-dev-secrets.sh`), the MySQL init script reads them from the container environment, and the JWT key is a Compose secret at `/run/secrets/jwt-private.pem`. The dev key file is made world-readable because Compose bind-mounts file secrets with the host file's permissions and the container user is not the file owner.
**Rejected.** One shared parameterised Dockerfile (`ARG MODULE`): fewer files, but the brief asks for one per service and each file reads on its own; Jib/Buildpacks (another tool to explain, less control over layers and user); running tests inside `docker build` (duplicates the CI stage and hides test reports in a layer).


## 24. Kubernetes manifests: probes, security, scaling
**Decision.** Plain YAML per service in `k8s/base/<service>/` (Deployment + ClusterIP Service), all settings visible in one file: `startupProbe` on `/actuator/health/liveness` (up to 3 min for a cold JVM), then liveness (restart only if the app itself is broken) and readiness (includes the DB, never Redis or circuit breakers); `RollingUpdate` with `maxUnavailable: 0, maxSurge: 1`; `preStop: sleep 10 s` (native sleep action, no shell needed) + Spring graceful shutdown 20 s inside `terminationGracePeriodSeconds: 45`; pod runs as uid 10001 with `runAsNonRoot`, read-only root filesystem (+ `emptyDir` on `/tmp`), all capabilities dropped, `RuntimeDefault` seccomp, no ServiceAccount token; requests 100m / 256Mi, limits 1 CPU / 512Mi. Non-secret settings come from one generated ConfigMap (`hospital-config-<hash>`): changing a value renames it and rolls the pods.
**Also.** appointment-service has no `replicas` field because its HorizontalPodAutoscaler owns the count (every `kubectl apply` would otherwise reset it). MySQL is a StatefulSet with a PVC and a headless Service, its init script mounted from a ConfigMap with mode 0555: a non-executable script is *sourced* by the MySQL entrypoint, and its `set -euo pipefail` then killed the entrypoint on first start (found in phase 8). Redis is a Deployment without persistence (cache + rate-limit counters only).
**Rejected.** A shared JSON patch injecting probes/security into all Deployments (fewer lines, but you cannot read one file and see what a pod gets); an init container that waits for MySQL (on a fresh install the services restart a few times until MySQL is ready; Kubernetes handles that and the readiness probe keeps traffic away).

## 25. Platform layer vs application layer (least-privilege deploys)
**Decision.** `k8s/platform/{dev,prod}` (Namespace, ResourceQuota, LimitRange, `jenkins-deployer` ServiceAccount/Role/RoleBinding/token) is applied once by a cluster admin (`scripts/kind-setup.sh`). `k8s/base` + `k8s/overlays/{dev,prod}` hold only workloads and are what Jenkins applies. The Role allows get/list/watch/create/update/patch on exactly the kinds in the overlays, `*/scale`, and read-only pods/logs/events/ReplicaSets; no delete, no Secrets, no exec, no RBAC, nothing cluster-scoped, one namespace per binding. Secrets are created out of band (`scripts/k8s-create-secrets.sh`), never committed (template: `k8s/secrets.example.yaml`).
**Why.** The brief lists namespace/quota/RBAC under `base`, but a namespace is cluster-scoped and Kubernetes forbids creating a Role that grants more than its creator holds, so a least-privilege deployer could only apply them if it were (nearly) cluster-admin.
**Trade-off.** Without delete rights, old generated ConfigMaps accumulate (harmless; `kubectl apply --prune` would need delete).

## 26. NGINX Ingress Controller v1.15.1 (final release)
**Decision.** Use the kind-flavoured `ingress-nginx` manifest pinned to `controller-v1.15.1`, patched with `nodeSelector: ingress-ready=true` so it runs on the control-plane node that publishes host ports 80/443 (the v1.15.1 manifest only tolerates that node and was scheduled on a worker: connection reset).
**Context.** The Kubernetes project retired ingress-nginx: best-effort maintenance ended in March 2026 and v1.15.1 is the last release, so it will receive no further security fixes. It is still what the brief specifies and what most existing clusters and interview questions use. The successor is the Gateway API (`HTTPRoute`) with an implementation such as Envoy Gateway or NGINX Gateway Fabric; the change would touch only `k8s/base/ingress/` and the setup script.

## 27. Bootstrap admin at startup (environments without demo data)
**Decision.** auth-service's `BootstrapAdminRunner` (an `ApplicationRunner`, after Flyway) creates one ADMIN from `hospital.bootstrap-admin.{username,email,password}` (env `BOOTSTRAP_ADMIN_*`, in Kubernetes from the *optional* Secret `hospital-admin`, created with a random password by `scripts/k8s-create-secrets.sh`). It goes through `UserService.createUser`, so the account gets the same normalisation, BCrypt hash and duplicate checks as `POST /api/auth/users`, and the request is validated with the same Bean Validation rules.
**Rules.** Off while the password is empty (local, test, Compose and dev use the seeded admin). Skipped as soon as *any* ADMIN exists, so rotating the Secret never resets a password that was changed later, and restarts are no-ops. Invalid settings (weak password, bad e-mail) stop the application: a failed rollout is visible, a prod without an admin is not. Two replicas starting together: the unique index lets one win, the other logs a warning. The password is never logged (`toString` masks it).
**Why.** prod runs migrations only (no demo seed, ADR 17), so without this nobody could create departments or doctors there, and the phase-9 prod smoke test could not book.
**Rejected.** A one-off Kubernetes Job inserting the admin with SQL (needs a BCrypt hash prepared outside the app, bypasses validation and auditing, and is one more manifest that must run exactly once); putting an admin into a prod-only Flyway migration (the password hash would live in Git); enabling the demo seed in prod.

## 28. Jenkins: one controller in Docker, configured as code
**Decision.** `jenkins/Dockerfile` extends `jenkins/jenkins:2.580.3-lts-jdk21` with the Docker CLI + buildx, kubectl, kustomize, kind and Trivy; plugins are pinned in `plugins.txt`; `jenkins/casc.yaml` (Configuration as Code + one Job DSL script) creates the admin user, the credentials and the pipeline job, so there is no setup wizard and the whole controller can be rebuilt from Git. It runs on the laptop's Docker daemon (socket mounted, the jenkins user joins the socket's group instead of running as root) and is attached to the `kind` Docker network, so it reaches the API server and the Ingress by container name. Builds run on the controller (2 executors, no agents). SonarQube Community Build runs next to it with its embedded database, behind a Compose profile so it only starts when wanted.
**Credentials.** `kubeconfig-deployer` (the least-privilege `jenkins-deployer` ServiceAccount, ADR 25) and `sonarqube-token` are read by JCasC from git-ignored files under `jenkins/secrets/` (`scripts/jenkins-setup.sh`, `scripts/sonarqube-setup.sh`); `dockerhub` is added by hand because it is the owner's personal token. The repository is private, so checkout from GitHub uses `github`, a fine-grained token limited to this repository with read-only Contents (`jenkins/secrets/github-token`); the job references it only when it is configured. The secret files have no trailing newline: JCasC's `readFile` keeps it and the admin password became `"…\n"` (found in phase 9). The Docker Hub login uses a throw-away `DOCKER_CONFIG` so the token never lands in the Jenkins home.
**Offline mode.** `./scripts/jenkins-setup.sh --offline` points the job at the bind-mounted working copy (`file:///repo`, needs `-Dhudson.plugins.git.GitSCM.ALLOW_LOCAL_CHECKOUT=true`), so a commit can be built before it is pushed. The default is the GitHub repository.
**Rejected.** Mounting the Docker socket into an agent container / Docker-in-Docker (more moving parts, and DinD needs `--privileged`); Kubernetes agents (the Jenkins Kubernetes plugin needs cluster-wide rights the deployer must not have); the setup wizard + manual plugin installation (not reproducible); installing Maven in the image (the wrapper already pins Maven and its checksum); SonarQube with PostgreSQL (one more container and ~300 MB for a single-user laptop; the embedded database cannot be upgraded, which does not matter here).
**Found while running it.** (1) Every Jenkins restart re-runs the Job DSL script, which regenerated the job *without* the Jenkinsfile's parameters until the next run (`buildWithParameters` → 400), so `casc.yaml` declares the same three parameters (keep both in sync). (2) SonarQube rejects webhooks to private addresses (SSRF protection), and Jenkins is `http://jenkins:8080` on the Docker network: `scripts/sonarqube-setup.sh` sets `sonar.validateWebhooks=false` on this laptop instance only (owner's decision, 2026-11-29); a shared SonarQube keeps it on and calls a public Jenkins URL. (3) In offline mode `pollSCM` builds every local commit within 5 minutes.
**Trade-off.** Anyone who can run a job can use the Docker socket, i.e. is root on the Docker host. Acceptable for a personal CI on a laptop; on a shared Jenkins, builds would run on isolated agents.

## 29. Pipeline design
**Decision.** Declarative `Jenkinsfile`: Checkout → `./mvnw clean verify` (JUnit published; JaCoCo's 80 % per-module check already fails here) → project-wide coverage gate with the Coverage plugin → SonarQube + `waitForQualityGate abortPipeline: true` (both skipped unless `RUN_SONAR`) → five `docker build`s in parallel, tagged `<short-sha>-<build-number>` → Trivy → `kind load` (`LOCAL_ONLY`) or `docker push` → deploy dev (`kustomize edit set image` in the workspace copy + `kubectl apply -k` + `rollout status` for MySQL and every Deployment) → `scripts/smoke-test.sh` through the Ingress → `input` → deploy prod + readiness through the Ingress. `post { failure }` runs `kubectl rollout undo` for the environment whose deploy had started (`DEPLOYING_TO`), `cleanup` empties the workspace.
**Trivy.** `--severity CRITICAL --ignore-unfixed --exit-code 1`, all five images scanned before failing, one report per image archived. `--ignore-unfixed`: a CRITICAL without a released fix cannot be acted on and would block every build. The scanner itself is a supply-chain risk: in March 2026 attackers published a malicious Trivy v0.69.4 and rewrote the `trivy-action` tags, so the image pins v0.76.2 by SHA-256 (as kubectl, kustomize and kind).
**Details.** `disableConcurrentBuilds` (two deploys must not overlap); the smoke test books and then cancels, so it leaves no data and can run forever; prod gets only a readiness check (no demo data, ADR 27); a deploy scales appointment-service back to 1 if the environment was scaled to 0, because the HPA does nothing at 0 and the Deployment has no `replicas` field (ADR 24).
**Rejected.** A shared library or scripted pipeline (declarative is what the brief asks for and reads top to bottom); rolling back with `kubectl apply` of the previous Git commit (needs the old image tags; `rollout undo` uses the ReplicaSets Kubernetes already keeps, `revisionHistoryLimit: 5`); smoke-testing prod with writes.

## 30. Fixing and accepting Trivy findings
**Found.** The first pipeline run failed the Trivy gate in all five images (11 CRITICAL findings with a fix available): Tomcat 10.1.55 (5 CVEs), Netty 4.1.135 (1), BouncyCastle 1.80.2 via `spring-cloud-starter` (1), Spring Framework 6.2.19 (3). This is the risk ADR 5 predicted: Spring Boot 3.5 is past free OSS support, so 3.5.16 still manages vulnerable versions.
**Fixed.** Parent POM overrides `tomcat.version` 10.1.59 and `netty.version` 4.1.139.Final (Boot's own version properties, the supported way to patch a managed library) and pins `bcprov-jdk18on` 1.87 in `dependencyManagement` (declared before the imported BOMs, so it wins). Each line names its CVEs and is to be removed when a Boot release includes the fix.
**Accepted.** The three Spring Framework CVEs are fixed publicly only in 7.0.9 (Spring Boot 4). None applies to this code: XsltView RCE (no view rendering), SSE with view fragments (no SSE, no views), WebFlux functional endpoints under DispatcherServlet (the gateway runs on Netty). They are listed in `.trivyignore` with the reason and `exp:2027-03-31`, after which Trivy reports them again and someone has to look.
**SonarQube findings (first analysis, quality gate OK).** 8 "vulnerabilities" = rule `java:S4502` (CSRF protection disabled) in the five `SecurityConfig` classes: intended, because the APIs are stateless and authenticate with a Bearer header, which a browser never attaches on its own (CSRF needs ambient credentials such as cookies). `java:S8696` in `SlotGenerator` is a false positive (`DayOfWeek` is an enum, `==` is right); `java:S1221` is a naming nit (`equal(...)` next to `equals`). The "Sonar way" gate judges new code, so the first analysis has no failing condition. Duplication 12.8 % comes from the deliberately copied plumbing classes (no shared module).
**Rejected.** Raising the gate to "fail on fixable CRITICAL in OS packages only" or dropping it to HIGH-free (hides real library issues); `--exit-code 0` with a report nobody reads; upgrading to Spring Boot 4 inside the CI phase (the brief keeps Boot 4 as an optional later step; ADR 5 lists what it involves).

## 31. Monitoring: plain Prometheus + Grafana manifests in `monitoring/`
**Decision.** A Kustomize directory applied once by an admin (`scripts/monitoring-setup.sh`, like `k8s/platform`): Prometheus v3.16 (Deployment, 2-day retention on an `emptyDir`), kube-state-metrics v2.20 (restart counts, HPA replicas), Grafana 13.3 with the datasource and one dashboard provisioned from files (`allowUiUpdates: false`: Git is the source of truth; Grafana's own database is an `emptyDir`). Both UIs through the existing NGINX Ingress (`grafana.hospital.local`, `prometheus.hospital.local`); Grafana's admin password is a random Secret, anonymous access is off.
**Scraping.** Prometheus finds targets through the Kubernetes API (`kubernetes_sd_configs`, role `pod`, only `hospital-dev`/`hospital-prod`) and keeps pods labelled `app.kubernetes.io/component=backend` on their port named `http`, so the application manifests needed no annotations and new pods (rollouts, HPA) appear automatically. Labels `namespace`, `pod`, `service` come from relabelling; Micrometer adds `application`. Prometheus and kube-state-metrics get **Roles in the two application namespaces only** (list/watch pods, plus deployments/statefulsets/HPAs for kube-state-metrics), not ClusterRoles.
**App change.** `management.metrics.distribution.percentiles-histogram.http.server.requests=true` (buckets 5 ms–10 s) in all five services: without histogram buckets Prometheus cannot compute a p95 across pods (Micrometer's client-side percentiles cannot be aggregated).
**Dashboard.** "Hospital services" (environment variable dev/prod): requests/s, 5xx share, p95, restarts (1 h) as stats; request rate, 4xx/5xx share, p95/p50 latency per service, JVM heap per pod against its limit, restarts per pod, CPU per pod (`process_cpu_usage × system_cpu_count`), and the HPA's current/desired/max replicas. Actuator calls are excluded from traffic panels.
**Rejected.** kube-prometheus-stack / Prometheus Operator via Helm (CRDs, operators and ~1.5 GB of RAM for a laptop; Helm is not in the brief, ADR 21); scraping cAdvisor for container CPU (needs `nodes/proxy`, a cluster-wide right); persistent volumes for Prometheus/Grafana (history across restarts is not worth the disk here); exposing Prometheus with authentication (the Ingress only listens on 127.0.0.1).
**Found while doing it.** The namespace ResourceQuota (`limits.cpu` 12) was sized for one surge pod, but `kubectl apply -k` rolls all five Deployments at once; with the HPA at 3 a full rollout hit "exceeded quota" and patient-service stayed on the old version. Raised to 16 CPU / 10Gi limits (requests unchanged).

## 32. Token verification during an auth-service outage: keep the keys, answer 503
**Found (phase 11, while documenting).** With auth-service stopped, valid tokens worked for ~4 minutes and then every authenticated request failed with **500**; doctor-service failed at once (its cache had already expired). The three services that fetch auth-service's public keys (patient, doctor, appointment) built `NimbusJwtDecoder.withJwkSetUri(...)` without a cache, so Spring used Nimbus' in-memory cache with a **5-minute lifetime**; the refetch got "connection refused", the decoder threw `AuthenticationServiceException`, and Spring Security's default failure handler rethrows that (a server-side problem, not a bad token) → generic 500. The gateway also answered login with 500 while auth-service was down (issue 21).
**Decision.** (1) Each decoder gets a Spring `ConcurrentMapCache` (`.cache(...)`): `SpringJWKSource` then keeps the key set **without expiry** and fetches again only when a token carries a key id (`kid`) that is not in the cached set — which is exactly what a key rotation looks like. Valid tokens keep working for their full lifetime (60 min) while auth-service is down. (2) `ProblemDetailAuthHandlers` also implements `AuthenticationFailureHandler` and is set on the `BearerTokenAuthenticationFilter` through `withObjectPostProcessor`: `AuthenticationServiceException` → **503 + `Retry-After: 10`** ProblemDetail, everything else → 401 as before. (3) The gateway's `UnavailableBackendExceptionHandler` (an `ErrorWebExceptionHandler` before Boot's default) maps `ConnectException` anywhere in the cause chain (no ready pod behind a route) and `AuthenticationServiceException` to the same 503 ProblemDetail.
**Tests.** Per service `JwtDecoderKeyCacheTest` (fake auth-service with the JDK `HttpServer`: key set lands in the given cache, valid tokens survive the fake auth-service stopping with one fetch, a rotated key is fetched on first use, unknown key + auth down = server-side `JwtException`, unknown key + auth up = `BadJwtException`) and `TokenVerificationUnavailableTest` (real filter chain: 503 + Retry-After vs 401). Gateway: `UnavailableBackendTest`, `KeysUnavailableTest`, `UnavailableBackendExceptionHandlerTest`. Removing the fix makes the cache test fail and the 503 test error with the original `AuthenticationServiceException`.
**Trade-offs.** A token with an unknown `kid` empties the cache before the refetch; during an auth outage that refetch fails, so one forged token could make later valid tokens fail until auth-service is back (the gateway verifies first, so such tokens reach a service only from inside the cluster). Keys are never "forgotten": removing a compromised key requires a restart of the services (or rotation, which adds a new `kid`). A pod that starts while auth-service is down has no keys and answers 503 until auth-service returns.
**Rejected.** A time-based cache of e.g. 1 hour (still a hard cliff during a longer outage, and a second knob to tune); bundling the public key in each service's config (no rotation without redeploying everything); calling auth-service per request to validate tokens (introspection: auth-service becomes a hot path and a single point of failure).
