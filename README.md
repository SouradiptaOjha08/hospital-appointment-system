# Hospital Appointment System

<!-- Badges: filled in phase 9 (Jenkins build, SonarQube quality gate, coverage) -->
![build](https://img.shields.io/badge/build-pending-lightgrey) ![coverage](https://img.shields.io/badge/coverage-%E2%89%A580%25%20gate-lightgrey) ![java](https://img.shields.io/badge/Java-21-blue) ![spring boot](https://img.shields.io/badge/Spring%20Boot-3.5.16-brightgreen)

Five Spring Boot microservices for booking hospital appointments: register and log in, find a doctor, see free
slots, book without double-booking, cancel, reschedule, and let doctors confirm and complete visits. The goal is
to take every Git commit through a Jenkins pipeline into Kubernetes (Kind); see [Status](#status) for how far it is.

## Architecture

```mermaid
flowchart LR
    client([Browser / Postman]) -->|HTTP| ingress[NGINX Ingress<br/>hospital.local]
    ingress --> gw

    subgraph cluster [Kubernetes namespace hospital-dev / hospital-prod]
        gw[api-gateway :8080<br/>routing · JWT check · CORS<br/>rate limit · correlation ID]
        auth[auth-service :8081<br/>users · BCrypt · RS256 JWT · JWKS]
        pat[patient-service :8082<br/>patient profiles]
        doc[doctor-service :8083<br/>departments · doctors · hours<br/>leave · slots]
        app[appointment-service :8084<br/>booking rules · idempotency]
        mysql[(MySQL 8<br/>auth_db · patient_db<br/>doctor_db · appointment_db)]
        redis[(Redis<br/>rate limits · doctor cache)]

        gw --> auth & pat & doc & app
        gw -. token buckets .-> redis
        app -->|OpenFeign + Resilience4j| pat
        app -->|OpenFeign + Resilience4j| doc
        pat & doc & app -. fetch public keys .-> auth
        doc -. cache .-> redis
        auth & pat & doc & app --> mysql
    end
```

- **No service registry, no config server**: Kubernetes Service DNS and ConfigMaps/Secrets do that job.
- **Database per service**: one schema and one DB user per service; no cross-service joins.
- **No shared library**: each service owns its entities and DTOs.

### Sequence: a patient books an appointment

```mermaid
sequenceDiagram
    autonumber
    actor P as Patient
    participant G as api-gateway
    participant A as appointment-service
    participant PS as patient-service
    participant DS as doctor-service
    participant DB as MySQL (appointment_db)

    P->>G: POST /api/appointments (Bearer JWT, Idempotency-Key)
    G->>G: verify JWT (JWKS), rate limit, add X-Correlation-Id
    G->>A: forward request
    A->>A: validate JWT again, role PATIENT
    A->>DB: Idempotency-Key seen before? (yes → return earlier result)
    A->>PS: GET /api/patients/me (caller's JWT relayed)
    PS-->>A: patient id
    A->>A: slot in the future and within 30 days?
    A->>DS: GET /api/doctors/{id}, /slots/validate?start=…
    DS-->>A: valid, slot end (working hours, leave, boundary)
    Note over A,DS: Retry + circuit breaker; dependency down → 503 + Retry-After
    A->>DB: BEGIN; insert idempotency key; patient overlap check;<br/>insert appointment (unique doctor_id, slot_start, active_slot); COMMIT
    alt slot already taken
        DB-->>A: unique index violation
        A-->>P: 409 SLOT_ALREADY_BOOKED
    else booked
        A-->>G: 201 Created + Location
        G-->>P: 201 Created
    end
```

## Quick start (Mac or Linux, no Docker needed)

```bash
./mvnw clean package -DskipTests
```

```bash
./scripts/run-local.sh
```

Then open **http://localhost:8080/swagger-ui.html** (all four APIs in one page; pick a service top right,
log in with `POST /api/auth/login`, click **Authorize** and paste the `accessToken`).
Stop everything with `./scripts/stop-local.sh`.

### Full stack in containers (MySQL + Redis + all five services)

```bash
./scripts/generate-dev-secrets.sh
```

```bash
docker compose up -d --build --wait
```

Same URL (only the gateway is published on the host). Stop with `docker compose down` (`-v` also deletes the
MySQL volume). The first `up` creates the four schemas and users and loads the demo seed.

### Kubernetes (Kind, Kustomize, NGINX Ingress)

```bash
./scripts/kind-setup.sh
```

```bash
./scripts/k8s-create-secrets.sh hospital-dev
```

```bash
kubectl apply -k k8s/overlays/dev
```

Images come from `kind load docker-image hospital/<service>:local --name kind-cluster` (after
`docker compose build`) or a registry. Add `127.0.0.1 hospital.local dev.hospital.local` to `/etc/hosts`, then
open `http://dev.hospital.local/swagger-ui.html`. Prod: the same with `hospital-prod` / `k8s/overlays/prod`
(no demo data, no Swagger UI).

### CI/CD (Jenkins + SonarQube + Trivy)

```bash
./scripts/jenkins-setup.sh
```

Jenkins at `http://localhost:8090` (user `admin`, password in `jenkins/secrets/jenkins-admin-password`), job
`hospital-appointment-system` from the `Jenkinsfile`: tests → coverage → SonarQube (optional) → images → Trivy →
dev → smoke test → approval → prod, with automatic rollback. SonarQube (optional, ~2 GB RAM):
`./scripts/sonarqube-setup.sh`.

### Monitoring (Prometheus + Grafana)

```bash
./scripts/monitoring-setup.sh
```

```bash
python3 scripts/load-test.py
```

Grafana at `http://grafana.hospital.local` (add `127.0.0.1 grafana.hospital.local prometheus.hospital.local` to
`/etc/hosts`): dashboard "Hospital services" with request rate, error rate, p95 latency, JVM heap, pod restarts,
CPU and the HPA's replicas. The load script makes appointment-service scale out and back.

Run all tests and the 80 % coverage gate:

```bash
./mvnw clean verify
```

## Demo users (seeded by Flyway, dev-only passwords)

| Username | Password | Role | Linked to |
|---|---|---|---|
| `admin` | `Admin@123` | ADMIN | – |
| `priya` | `Patient@123` | PATIENT | patient 1 (Priya Sharma) |
| `rahul` | `Patient@123` | PATIENT | patient 2 (Rahul Verma) |
| `dr.mehta` | `Doctor@123` | DOCTOR | doctor 1, Cardiology, 30-min slots, Mon–Fri 09–13 & 14–17 |
| `dr.iyer` | `Doctor@123` | DOCTOR | doctor 2, Cardiology, 15-min slots, Mon/Wed/Fri 10–14, Sat 09–12 |
| `dr.kumar` | `Doctor@123` | DOCTOR | doctor 3, Orthopaedics, 30-min slots, Tue/Thu 09–13, Sat 10–13 |
| `dr.rao` | `Doctor@123` | DOCTOR | doctor 4, Paediatrics, 15-min slots, Mon–Fri 09–12 |
| `dr.nair` | `Doctor@123` | DOCTOR | doctor 5, Orthopaedics, 20-min slots, Mon–Sat 16–20 |

Times are hospital-local (Asia/Kolkata). The seed also gives Dr Mehta and Dr Rao an upcoming leave day.
These passwords exist only in the demo seed (as BCrypt hashes); the seed is never loaded in production.
Production starts without these users: auth-service creates a single `admin` from the `hospital-admin` Secret
(random password, see `scripts/k8s-create-secrets.sh`), and that admin creates departments and doctors.

## Modules

| Module | Port | Responsibility |
|---|---|---|
| `api-gateway` | 8080 | Single entry point: routing, JWT validation, Redis rate limiting, CORS, correlation ID, aggregated Swagger UI |
| `auth-service` | 8081 | Registration, login, BCrypt, RS256 JWT issuing, JWKS endpoint |
| `patient-service` | 8082 | Patient profiles; patients see only their own, admins see all |
| `doctor-service` | 8083 | Departments, doctors, weekly hours, leave, slot generation, Redis cache |
| `appointment-service` | 8084 | Book / cancel / reschedule / status lifecycle, idempotency, Feign + Resilience4j |

## Business rules (each one has tests)

1. One live booking per doctor slot: unique index on `(doctor_id, slot_start, active_slot)` + `@Version`; a 10-thread race test proves exactly one 201 and the rest 409.
2. A patient cannot have two overlapping appointments.
3. Only future slots, at most 30 days ahead, inside the doctor's working hours, not on leave days.
4. Lifecycle `BOOKED → CONFIRMED → COMPLETED`, `BOOKED/CONFIRMED → CANCELLED`, `CONFIRMED → NO_SHOW`; anything else is 409.
5. Patients cancel up to 2 hours before; admins any time.
6. Reschedule = cancel + rebook in one transaction.
7. `Idempotency-Key` on booking: retries never create duplicates.
8. Lists support paging, sorting and filters (doctor, patient, date range, status).
9. Auditing on every entity (`createdAt`, `updatedAt`, `createdBy`, `updatedBy`).
10. Roles: PATIENT books and cancels their own; DOCTOR sees their schedule and marks COMPLETED / NO_SHOW; ADMIN manages everything.

## Tech stack

Java 21 · Spring Boot 3.5.16 · Spring Cloud 2025.0.3 (Gateway, OpenFeign) · Resilience4j 2.2 · Spring Security
(OAuth2 Resource Server, RS256 JWT) · Spring Data JPA / Hibernate · Flyway · H2 (local/test) · MySQL 8.4 ·
Redis 7 · springdoc-openapi 2.10 · JUnit 5 / Mockito / AssertJ · JaCoCo (80 % gate) · Maven Wrapper ·
Docker · Kubernetes (Kind, Kustomize, NGINX Ingress) · Jenkins · SonarQube · Trivy · Prometheus · Grafana.

## Guides

| Guide | Status |
|---|---|
| [00 Overview](docs/00-overview.md) | phase 11 |
| [01 Prerequisites](docs/01-prerequisites.md) | phase 11 |
| [02 Run locally](docs/02-run-locally.md) | phase 11 |
| [03 Code walkthrough](docs/03-code-walkthrough.md) | phase 11 |
| [04 Testing](docs/04-testing.md) | phase 11 |
| [05 Docker](docs/05-docker.md) | phase 11 |
| [06 Docker Compose](docs/06-docker-compose.md) | phase 11 |
| [07 Kubernetes (Kind)](docs/07-kubernetes-kind.md) | phase 11 |
| [08 Jenkins setup](docs/08-jenkins-setup.md) | phase 11 |
| [09 CI/CD pipeline](docs/09-cicd-pipeline.md) | phase 11 |
| [10 Monitoring](docs/10-monitoring.md) | phase 11 |
| [11 Troubleshooting](docs/11-troubleshooting.md) | phase 11 |
| [12 Design decisions](docs/12-design-decisions.md) | **written (ADRs 1–21)** |
| [13 Interview prep](docs/13-interview-prep.md) | phase 11 |
| [14 CV bullets](docs/14-cv-bullets.md) | phase 11 |

API collection: [`postman/`](postman/) (import the collection and one of the two environments; run the folders in order).

## Status

Phases 1–10 (code, tests, API docs, Docker + Compose, Kubernetes, Jenkins CI/CD, monitoring) are done; phase 11 (guides) follows.
See [PROGRESS.md](PROGRESS.md) for what was verified and how.
