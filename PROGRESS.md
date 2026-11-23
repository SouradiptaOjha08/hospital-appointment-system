# PROGRESS

Last updated: 2026-11-24, end of phase 6 (last phase on the Mac). Branch `main`.
Start a new session with: **"Read PROGRESS.md and continue from phase 7"** (read `CLAUDE.md` too, then run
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
| 7 | Docker + Docker Compose | ⏭ next (Linux) | |
| 8 | Kubernetes (Kind + Kustomize) | ⏳ | |
| 9 | Jenkins (Sonar, Trivy, deploy, smoke, rollback) | ⏳ | |
| 10 | Monitoring (Prometheus, Grafana) | ⏳ | |
| 11 | Documentation (docs 00–14) + walk-through of 01→09 | ⏳ (docs/12 already written) | |

## What was verified, and how

**Automated: `./mvnw clean verify`** (JDK 21, Maven 3.9.16 via wrapper), all green, 187 tests:

| Module | Tests | Line coverage (gate 80 %) |
|---|---|---|
| api-gateway | 26 | 97.5 % |
| auth-service | 30 | 94.8 % |
| patient-service | 15 | 91.7 % |
| doctor-service | 37 | 93.0 % |
| appointment-service | 79 | 94.0 % |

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

**Not verified yet:** anything in containers built from our own Dockerfiles, Kubernetes, Jenkins, SonarQube,
Trivy, Prometheus/Grafana (phases 7–10). Nothing has been built as an image or pushed to Docker Hub.

## Configuration reference (needed from phase 7)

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
- Images worked with: `mysql:8.4` (8.4.13), `redis:7.4-alpine`.

## Open issues and known gaps

1. **Rule 2 race:** the patient-overlap check is check-then-insert. One patient booking two *different* doctors at
   the same instant could get both. (Rule 1, same slot, has no such gap.) Options: lock the patient's rows with
   `SELECT … FOR UPDATE` before the check, or a per-patient advisory lock.
2. **Idempotent replay** returns the appointment's current state, not a stored copy of the first response.
3. **Idempotency cleanup job** runs on every replica (harmless; ShedLock would dedupe).
4. **No refresh tokens / revocation**: a JWT is valid until it expires (60 min).
5. **No Testcontainers**: MySQL-specific behaviour is only checked manually / in Compose (ADR 19).
6. **Boot 3.5 is past free OSS support**: Trivy may flag CVEs; override versions in the parent POM (ADR 5).
7. Docs 00–11, 13, 14 are not written yet (phase 11).
8. Gateway on macOS logs one harmless `MacOSDnsServerAddressStreamProvider` ERROR at startup (Netty native DNS
   resolver missing); does not occur on Linux.

## Lessons from the Mac checks (useful on Linux too)

- Colima only shares `$HOME` with its VM: a bind mount from `/tmp` arrives as an empty directory (MySQL init
  script "is a directory"). On Linux Docker Engine this does not apply, but keep compose files' mounts inside the repo.
- Spring Boot `@WebMvcTest`/`@DataJpaTest` slices need `@ActiveProfiles("test")`, because `spring.profiles.default=local`.
- `@SpringBootTest(RANDOM_PORT)` in the gateway must not use `@AutoConfigureWebTestClient` (mock binding has no host;
  CORS calls the origin malformed).
- Re-stubbing a Mockito mock that already has an answer: use `doThrow(...).when(mock).call(...)`.

## Next steps: phase 7 on the Linux machine (x86_64, 16 GB)

1. Clone, then check the toolchain: `java -version` (21), `docker version` (Docker Engine, not Desktop),
   `docker compose version`. Confirm `uname -m` prints `x86_64`.
2. Read `CLAUDE.md` and this file; run `./mvnw clean verify` and confirm 187 tests pass.
3. Write a multi-stage `Dockerfile` per service: `eclipse-temurin:21-jdk` build stage running
   `./mvnw -pl <module> -am package -DskipTests`, then `java -Djarmode=tools -jar app.jar extract --layers --launcher`
   (the jar already has 4 layers: dependencies, spring-boot-loader, snapshot-dependencies, application);
   `eclipse-temurin:21-jre` runtime, non-root user, `-XX:MaxRAMPercentage=75`, `EXPOSE`, `HEALTHCHECK` optional.
   Add `.dockerignore` (target/, .git/, *.iml, .idea/).
4. `docker-compose.yml`: mysql (8.4, init SQL above mounted from the repo, healthcheck), redis (7.4-alpine), the five
   services with `SPRING_PROFILES_ACTIVE=docker`, the env vars in the table, the JWT key as a Compose secret mounted
   at `/run/secrets/jwt-private.pem`, `depends_on: condition: service_healthy`, only the gateway port published.
5. Verify in containers: everything listed under "Manual" above (booking flow, 10-patient race → 1 × 201 + 9 × 409,
   429s from the gateway, Redis keys, 503 when patient-service is stopped), plus `docker image ls` sizes and
   `docker inspect` user is non-root.
6. Commit (`feat(docker): …`), update this file, summarise, wait for "go ahead".

Phases 8–11 follow the original prompt in `hospital-appointment-claude-code-prompt.md` (RAM budget ≈ 12 GB:
1 replica per service in the prod overlay, scale `hospital-dev` to 0 while testing prod, stop SonarQube /
Prometheus / Grafana when not needed; build images on Linux only).
