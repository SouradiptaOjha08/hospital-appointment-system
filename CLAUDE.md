# CLAUDE.md

Hospital appointment booking system: five Spring Boot microservices (Maven multi-module) taken from a Git commit
through Jenkins into Kubernetes (Kind). It is the owner's interview portfolio project: every file must be
explainable, so prefer conventional patterns and write non-obvious decisions into `docs/12-design-decisions.md`
(reason + rejected alternative).

**Current state and next steps: read [`PROGRESS.md`](PROGRESS.md) first.** The original brief is
`hospital-appointment-claude-code-prompt.md` (phases, required docs, Kubernetes and Jenkins requirements).

## Working agreement

- Work in the phases listed in the brief. After each phase: run `./mvnw clean verify` (plus that phase's
  Docker/Kubernetes commands) and make it pass; commit with a conventional message (`feat:`, `fix:`, `test:`,
  `ci:`, `docs:`, `chore:`); update `PROGRESS.md`; summarise (what was built, key files, 3–5 interview concepts);
  then **wait for "go ahead"**.
- Never say something works without running it. Report failures with their output.
- Do not add technologies that are not in the brief without asking first.
- If a version/tag does not exist, pick the closest stable one and say so.
- **No AI attribution anywhere** (owner's rule): no `Co-Authored-By` trailer, no "Generated with" line in
  commits, PR descriptions or files. Commits are authored by the owner's git identity only.

## Two machines

| | Mac M1, 8 GB (arm64) | Linux, 16 GB (x86_64) |
|---|---|---|
| Phases | 1–6 (done) | 7–11 |
| Allowed | Maven builds/tests, `local` profile. Docker **only via Colima** (`colima start`) for short checks such as MySQL/Redis containers; stop it afterwards (`colima stop`) | Everything: Docker via **Colima** too (`colima start`; VM 6 CPU / 8 GB), Compose, Kind, Jenkins, SonarQube, Prometheus, Grafana |
| Never | build images for the cluster or push images (Mac images are arm64; the cluster is x86_64, Docker platform `linux/amd64`) | – |

RAM budget on Linux ≈ 12 GB: 1 replica per service in the prod overlay; scale `hospital-dev` to 0 while testing
prod; stop SonarQube/Prometheus/Grafana when not needed. On Linux the project deploys into the user's existing
3-node Kind cluster `kind-cluster` (context `kind-kind-cluster`; their choice): never delete or recreate it.
The Ingress is at `http://dev.hospital.local` / `http://hospital.local` (`/etc/hosts` + the persisted sysctl
`net.ipv4.ip_unprivileged_port_start=80`, PROGRESS issue 12). After a Colima restart run `./scripts/kind-setup.sh`
first (issue 18).

## Stack and versions (checked on Maven Central, Nov 2026)

Java 21 · Spring Boot **3.5.16** (chosen over 4.x, ADR 5) · Spring Cloud **2025.0.3** (Gateway
`spring-cloud-starter-gateway-server-webflux`, OpenFeign 4.3.3) · Resilience4j 2.2.0 (`resilience4j-spring-boot3`
+ AOP) · springdoc-openapi **2.10.1** · Flyway 11.7 + `flyway-mysql` · H2 2.3.232 · MySQL Connector/J 9.7 ·
JaCoCo 0.8.16 (80 % line gate per module) · sonar-maven-plugin 5.9 · Maven 3.9.16 via wrapper 3.3.4 (only-script,
SHA-256 pinned). Containers checked with `mysql:8.4` and `redis:7.4-alpine`.

## Commands

```bash
./mvnw clean verify                                  # all tests + coverage gate (the CI command)
./mvnw -pl doctor-service clean verify               # one module
./mvnw -pl appointment-service test -Dtest=ConcurrentBookingIntegrationTest
./mvnw clean package -DskipTests && ./scripts/run-local.sh   # all services on H2; stop: ./scripts/stop-local.sh
```

CI: `./scripts/jenkins-setup.sh [--offline]` (Jenkins http://localhost:8090), `./scripts/sonarqube-setup.sh`
(http://localhost:9000, stop it when done), `./scripts/smoke-test.sh http://dev.hospital.local`,
`./scripts/e2e-check.sh http://dev.hospital.local`. The manual prod approval in Jenkins is the owner's click, never automated.
Monitoring: `./scripts/monitoring-setup.sh` (Grafana http://grafana.hospital.local, Prometheus
http://prometheus.hospital.local), load: `./scripts/load-test.sh`. No Python anywhere: the owner
does not read Python, so scripts are bash + curl + jq. In zsh write `"${s}:local"`, never
`"$s:local"` (`:l` is a zsh modifier and silently lowercases/truncates the image name).

Swagger UI for everything: `http://localhost:8080/swagger-ui.html`. Postman: `postman/`. Demo users: README.

## Code conventions

- Package per service `com.hospital.<service>` with `config`, `controller`, `dto`, `entity`, `repository`,
  `service`, `security`, `exception`, `web` (+ `client` in appointment-service, `bootstrap` in auth-service: first ADMIN at startup, ADR 27). DTOs are records.
- **No shared module.** Plumbing classes (SecurityConfig, ProblemDetailAuthHandlers, CorrelationIdFilter,
  GlobalExceptionHandler, BaseEntity, CurrentUser, ...) are deliberately copied per service; change all copies together.
- Errors: RFC 7807 `ProblemDetail` via each service's `GlobalExceptionHandler`; type `https://hospital.local/problems/<slug>`;
  business errors carry a `code`. 400 malformed · 409 state conflict · 422 business rule · 503 dependency down (ADR 14).
- Security: every service is a stateless resource server validating RS256 tokens from auth-service's JWKS; roles
  from the `roles` claim; user id = `sub`. Authorization with `@PreAuthorize` and service-layer ownership checks.
- Persistence: Flyway owns the schema (`ddl-auto=validate`); never edit an applied migration. SQL must run on
  both H2 (MySQL mode) and MySQL 8. Enums: `@Enumerated(STRING)` + `@JdbcTypeCode(SqlTypes.VARCHAR)`.
  Every entity extends `BaseEntity` (`@Version` + audit columns). Seeds: `db/seed/R__*.sql`, `INSERT IGNORE`,
  fixed ids (users 1 admin, 2–3 patients, 4–8 doctors; patients 1–2; doctors 1–5).
- Time: wall-clock values are `LocalDate/LocalTime/LocalDateTime` in Asia/Kolkata from an injected `Clock`;
  audit values are UTC `Instant`. Keep `hibernate.type.java_time_use_direct_jdbc=true` in every JPA service (ADR 16).
- Combine JPA Specifications with `Specification.allOf(...)` (not the deprecated `where`).
- appointment-service: no remote calls inside `@Transactional` (BookingService → AppointmentWriter); Resilience4j
  fallbacks go on `@Retry` (outer), not `@CircuitBreaker`.
- Caching (doctor-service): constants in `CacheNames`; every write that changes a cached view evicts it.

## Testing conventions

- Every Spring test uses `@ActiveProfiles("test")` (slices too: the default profile is `local`).
- Act as a user in MockMvc with the per-service `TestJwt.user(userId, "ROLE")` helper (sub + roles claim).
- Gateway tests run the real server (`RANDOM_PORT`) against an in-process Reactor Netty stub that serves a real
  JWKS; do not add `@AutoConfigureWebTestClient` there.
- appointment-service integration tests extend `AbstractAppointmentIT` (mocks the two Feign interfaces only;
  adapters, retries and circuit breakers are real). Re-stub with `doThrow/doReturn(...).when(mock)`.
- Tests run with `-Duser.timezone=Asia/Kolkata` (parent POM) on purpose.
- No Testcontainers (ADR 19); verify MySQL/Redis behaviour in Compose.
