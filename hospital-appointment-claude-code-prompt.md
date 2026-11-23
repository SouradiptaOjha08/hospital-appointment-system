# Prompt for Claude Code: Hospital Appointment Booking System (Java 21, Spring Boot 3, Jenkins → Kubernetes)

> Copy everything below this line into Claude Code, run from an empty folder.
> Replace the `<PLACEHOLDERS>` first.

---

## Who I am and why this project exists

I am a Java backend developer (3+ years, Spring Boot microservices, REST APIs, OAuth2, RBAC, Redis, MySQL, Jenkins, Docker, Kubernetes) preparing for Java backend / DevOps interviews in India. I need ONE portfolio project that proves, end to end, that I can build Java microservices AND take them from a Git commit through a Jenkins CI/CD pipeline into Kubernetes pods.

Interviewers will ask me to explain every design decision and every file. So:
- Prefer clear, conventional, well-known patterns over clever ones.
- Do not add any technology that is not listed in this prompt without asking me first.
- Every non-obvious decision must be written down in `docs/` with the reason and the alternative you rejected.

My details for configuration:
- GitHub repo: `<GITHUB_USERNAME>/hospital-appointment-system`
- Docker Hub username: `<DOCKERHUB_USERNAME>`
- Machines: a Linux machine with 16 GB RAM runs everything (Docker Engine, Kind, Jenkins, SonarQube, monitoring). I also write code on a Mac M1 with 8 GB RAM, and only run the `local` H2 profile there. Write all setup guides for Linux; add a short Mac note only in `docs/02-run-locally.md`.
- RAM budget: the whole stack must fit in about 12 GB on the Linux machine. Use Docker Engine, not Docker Desktop. In the `prod` overlay, run 1 replica per service locally, not 2. The guides must show how to scale `hospital-dev` to 0 while testing prod, and how to stop SonarQube, Prometheus and Grafana when they aren't needed.
- Images are built on the Linux machine, which is x86_64/amd64. Never push images built on the Mac (arm64) to the cluster. Explain this CPU-architecture mismatch in the troubleshooting guide.

## How I want you to work

1. Start in plan mode. Show me the full plan (modules, endpoints, data model, phases) before writing code. Wait for my approval.
2. Build in the phases listed at the bottom. After each phase:
   - run `./mvnw clean verify` (and any Docker/Kubernetes commands for that phase) and make them pass — never say a phase is done without running it;
   - make a Git commit with a clear conventional-commit message (`feat:`, `test:`, `ci:`, `docs:` …);
   - give me a short summary: what was built, which files matter most, and 3–5 concepts I must be able to explain in an interview;
   - wait for my "go ahead" before starting the next phase.
3. If a version, plugin or image tag you planned to use does not exist or does not resolve, pick the closest working stable one and tell me.
4. **Two machines.** I'm building phases 1–6 on a Mac M1 (8 GB RAM). On the Mac:
   - only run Maven builds, tests and the `local` H2 profile;
   - do not run Docker, Docker Compose, Kind, Jenkins, SonarQube, Prometheus or Grafana — not even to "quickly verify";
   - never build or push container images (the Mac makes arm64 images; the cluster is amd64).

   Phases 7–11 will run on my Linux machine (x86_64, 16 GB RAM), in a new Claude Code session that will not remember this one.
5. **Handover before switching machines.** At the end of phase 6, before I move to Linux:
   - create `PROGRESS.md` listing completed phases, what was verified and how, open issues and known gaps, and the exact next steps for phase 7;
   - create `CLAUDE.md` at the repo root with the project overview, the tech stack and version decisions, coding conventions, build/test commands, the two-machine rule above, and a pointer to `PROGRESS.md`;
   - make sure `mvnw` is committed as executable, then commit and push everything to GitHub.

   When a new session starts on Linux and I say "Read PROGRESS.md and continue from phase 7", read both files first. Then confirm the build passes with `./mvnw clean verify` before writing anything new. Keep `PROGRESS.md` updated at the end of every later phase as well.

## Tech stack (fixed)

| Area | Choice |
|---|---|
| Language | Java 21 (use records for DTOs, pattern-matching `switch`, `spring.threads.virtual.enabled=true` for virtual threads) |
| Framework | Spring Boot 3.5.x (latest 3.x patch) + the matching Spring Cloud 2025.0.x release train |
| Build | Maven multi-module with Maven Wrapper (`./mvnw`) |
| Persistence | Spring Data JPA + Hibernate, Flyway migrations |
| Database | **H2** for `local` and `test` profiles (in-memory, H2 console enabled locally). **MySQL 8** for `docker` and `k8s` profiles, so data survives pod restarts and all replicas share one database |
| Cache | Redis via Spring Cache (`@Cacheable`, `@CacheEvict`), with a simple in-memory cache fallback in the `local` profile |
| Security | Spring Security, OAuth2 Resource Server, JWT signed with RS256, roles `PATIENT`, `DOCTOR`, `ADMIN`, method security with `@PreAuthorize` |
| Gateway | Spring Cloud Gateway |
| Service-to-service calls | Spring Cloud OpenFeign + Resilience4j circuit breaker, retry and timeout |
| Service discovery | **None extra** — use Kubernetes Service DNS in the cluster and Docker Compose service names locally. No Eureka, no Config Server (config comes from ConfigMaps and Secrets). Explain this choice in the docs |
| API docs | springdoc-openapi (Swagger UI per service, aggregated through the gateway) + an exported Postman collection in `postman/` |
| Validation & errors | Jakarta Bean Validation, global `@RestControllerAdvice` returning RFC 7807 `ProblemDetail` |
| Observability | Spring Boot Actuator, Micrometer Prometheus registry, structured JSON logs with a correlation ID passed through the gateway |
| Testing | JUnit 5, Mockito, AssertJ, `@WebMvcTest`, `@DataJpaTest`, `@SpringBootTest` integration tests on H2, JaCoCo with an **80% line coverage gate** that fails the build |
| Code quality | SonarQube (Community) analysis + quality gate in the pipeline |
| Containers | Multi-stage Dockerfile per service, `eclipse-temurin:21` JDK for build and JRE for runtime, non-root user, Spring Boot layered jars, `.dockerignore`, JVM flag `-XX:MaxRAMPercentage=75` |
| Local stack | Docker Compose (all services + MySQL + Redis) |
| Kubernetes | Kind multi-node cluster (1 control plane, 2 workers), NGINX Ingress Controller, Kustomize with `base` + `overlays/dev` + `overlays/prod` |
| CI/CD | Jenkins declarative `Jenkinsfile` |
| Image scanning | Trivy |
| Registry | Docker Hub (also support `kind load docker-image` for fully offline local runs) |
| Monitoring | Prometheus + Grafana in the cluster, one provisioned dashboard (request rate, error rate, p95 latency, JVM memory, pod restarts) |

## Architecture

Five Spring Boot applications in one Git repo (Maven multi-module). No shared domain library — each service owns its own entities and DTOs (explain why in docs). Database-per-service: separate H2 databases locally, separate schemas in one MySQL instance in Docker/Kubernetes (document this trade-off vs one MySQL per service).

| Module | Port | Responsibility |
|---|---|---|
| `api-gateway` | 8080 | Single entry point, routing, JWT validation, correlation ID, rate limiting with the Redis rate limiter, CORS |
| `auth-service` | 8081 | User registration and login, BCrypt password hashing, issues RS256 JWTs, exposes a JWKS endpoint that other services use to validate tokens |
| `patient-service` | 8082 | Patient profiles (name, DOB, gender, phone, email, blood group, emergency contact), patient can only read/update their own profile, admin can see all |
| `doctor-service` | 8083 | Departments, doctors, weekly working hours, slot generation (configurable slot length, e.g. 15 or 30 min), doctor leave days. Cache doctor lists and available slots in Redis, evict on any schedule change |
| `appointment-service` | 8084 | Book, view, cancel, reschedule appointments. Calls patient-service and doctor-service through OpenFeign with a circuit breaker and a clear fallback error |

Include a Mermaid architecture diagram in `README.md` and a sequence diagram for "patient books an appointment".

## Business rules (this is what makes it more than CRUD — test each one)

1. A doctor's slot can be booked by only one patient. Enforce with a **database unique constraint on (doctor_id, slot_start)** plus JPA optimistic locking (`@Version`). Write a test that fires concurrent booking requests for the same slot and proves exactly one succeeds and the rest get HTTP 409.
2. A patient cannot have two appointments that overlap in time.
3. Bookings only for future slots, within the next 30 days, inside the doctor's working hours and not on the doctor's leave days.
4. Status lifecycle: `BOOKED → CONFIRMED → COMPLETED`, or `BOOKED/CONFIRMED → CANCELLED`, or `CONFIRMED → NO_SHOW`. Reject invalid transitions with 409. Model the transitions in one place (enum with allowed transitions or a `switch`).
5. Patients can cancel up to 2 hours before the slot; admins can cancel any time.
6. Rescheduling = atomic cancel + rebook in one transaction.
7. `POST /appointments` accepts an `Idempotency-Key` header so a retried request does not create a duplicate booking.
8. List endpoints support pagination, sorting and filtering (by doctor, patient, date range, status).
9. JPA auditing on all entities (`createdAt`, `updatedAt`, `createdBy`).
10. Role rules: PATIENT books/cancels own appointments; DOCTOR sees own schedule and marks appointments COMPLETED/NO_SHOW; ADMIN manages departments, doctors and everything else.

Seed data via Flyway for local runs: 3 departments, 5 doctors with schedules, 1 admin user, 2 patient users (credentials listed in the README).

## Project layout

```
hospital-appointment-system/
├── pom.xml                      # parent POM, dependency management, JaCoCo, Sonar config
├── mvnw, .mvn/
├── api-gateway/  auth-service/  patient-service/  doctor-service/  appointment-service/
│   └── each: src/main, src/test, Dockerfile, application.yml + application-{local,test,docker,k8s}.yml
├── docker-compose.yml           # full local stack
├── k8s/
│   ├── base/                    # namespace, deployments, services, configmaps, secrets (templates), ingress, mysql statefulset, redis, hpa, pdb, quota, limitrange, rbac
│   └── overlays/dev/ , overlays/prod/   # replicas, resources, image tags
├── kind/kind-cluster.yaml       # 1 control plane + 2 workers, ingress port mappings
├── jenkins/                     # Dockerfile for a Jenkins image with JDK 21, Maven, Docker CLI, kubectl, kustomize, trivy; plugins.txt
├── Jenkinsfile
├── monitoring/                  # Prometheus scrape config, Grafana datasource + dashboard JSON
├── postman/                     # collection + environment
├── scripts/                     # one-command setup/teardown scripts (cluster up, deploy, smoke test, destroy)
└── docs/                        # step-by-step guides (see below)
```

## Kubernetes requirements

- Namespaces `hospital-dev` and `hospital-prod`.
- Deployment per service with: resource requests/limits (keep each Spring service around 256Mi request / 512Mi limit so it fits on a laptop), liveness and readiness probes on Actuator health groups, a startup probe for slow JVM starts, rolling update strategy (`maxUnavailable: 0`, `maxSurge: 1`), graceful shutdown (`server.shutdown=graceful` + `preStop` sleep).
- ClusterIP Services for everything; only the gateway is exposed, through an Ingress (`hospital.local`).
- MySQL as a StatefulSet with a PersistentVolumeClaim; Redis as a Deployment.
- ConfigMaps for non-secret config, Secrets for DB passwords and the JWT private key (commit only templates/examples, never real secrets; document how to create them with `kubectl create secret`).
- HorizontalPodAutoscaler for `appointment-service` (CPU-based; include metrics-server install in the guide).
- PodDisruptionBudget for the gateway and appointment-service.
- ResourceQuota and LimitRange per namespace.
- A `jenkins-deployer` ServiceAccount with a least-privilege Role/RoleBinding (only what is needed to apply manifests in the target namespace) and a kubeconfig for it that Jenkins uses — not cluster-admin.

## Jenkins pipeline requirements (`Jenkinsfile`)

Declarative pipeline, stages:

1. **Checkout**
2. **Build & Unit Test** — `./mvnw clean verify`, publish JUnit results
3. **Code Coverage** — publish JaCoCo report; fail under 80%
4. **SonarQube Analysis** + **Quality Gate** (`waitForQualityGate abortPipeline: true`) — make this stage skippable with a boolean parameter `RUN_SONAR` because SonarQube is RAM-heavy on a laptop
5. **Docker Build** — all five images in parallel, tagged with the short Git SHA and the build number (never only `latest`)
6. **Trivy Scan** — fail on CRITICAL vulnerabilities
7. **Push Images** — to Docker Hub using Jenkins credentials (`withCredentials`), or `kind load` when parameter `LOCAL_ONLY` is true
8. **Deploy to Dev** — `kustomize edit set image` + `kubectl apply -k k8s/overlays/dev`, then `kubectl rollout status` for every deployment with a timeout
9. **Smoke Test** — script that logs in, books an appointment through the Ingress and checks the HTTP codes
10. **Manual Approval** — `input` step
11. **Deploy to Prod** — same as dev with the prod overlay
12. **Post** — on failure, automatic `kubectl rollout undo` for the failed environment; always archive reports and clean the workspace

No credentials or secrets in the Jenkinsfile or Git history — only Jenkins credential IDs.

## Documentation — the most important deliverable for me

At the end of the project, create a `docs/` folder of **step-by-step guides that I can follow from zero on a fresh machine** and reproduce everything myself. Each guide must have these sections:

- **What it is and why this project uses it** (2–5 sentences, plain English)
- **Prerequisites** (exact versions and install commands for macOS, Windows/WSL2 and Ubuntu where they differ)
- **Steps** — numbered, every command in a copy-paste code block, each followed by **expected output** and **how to verify it worked**
- **Common errors and fixes** (at least 5 real ones per guide, e.g. port conflicts, ImagePullBackOff, CrashLoopBackOff, OOMKilled, readiness probe failures, Jenkins cannot reach the Kind API server, Docker socket permission denied)
- **Cleanup** commands
- **Interview questions on this topic** with short, correct answers based on THIS project's code

Guides to write:

| File | Content |
|---|---|
| `docs/00-overview.md` | Architecture, request flow, why each technology, how to read the repo, recommended reading order of the guides |
| `docs/01-prerequisites.md` | Install JDK 21, Maven, Git, Docker Desktop/Engine, kubectl, Kind, Kustomize, Trivy; minimum RAM/CPU for the full stack and what to switch off on smaller machines |
| `docs/02-run-locally.md` | Run each service with the `local` profile on H2, H2 console, get a JWT, call APIs via Swagger and Postman, full booking walkthrough |
| `docs/03-code-walkthrough.md` | Layer by layer (controller → service → repository → entity), security filter chain and JWT flow, OpenFeign + circuit breaker, caching, double-booking prevention, idempotency, error handling — with file paths |
| `docs/04-testing.md` | Test pyramid in this repo, how to run each kind of test, how to read the JaCoCo report, how the concurrency test works |
| `docs/05-docker.md` | Explain the multi-stage Dockerfile line by line, build/run/inspect a single image, image size before vs after layering, non-root user, push to Docker Hub |
| `docs/06-docker-compose.md` | Bring up the full stack with MySQL and Redis, logs, health checks, networking between containers, teardown |
| `docs/07-kubernetes-kind.md` | Create the Kind cluster, install NGINX Ingress and metrics-server, explain every manifest in `k8s/base`, Kustomize overlays, create secrets, deploy, `/etc/hosts` for `hospital.local`, verify pods/services/ingress, scale, rolling update, rollback, HPA load test, debug with `kubectl describe/logs/exec/port-forward` |
| `docs/08-jenkins-setup.md` | Run Jenkins in Docker using the custom image, unlock and install plugins, give it access to the Docker daemon, connect the Jenkins container to the `kind` Docker network and use `kind get kubeconfig --internal` with the `jenkins-deployer` ServiceAccount, add credentials (GitHub, Docker Hub, kubeconfig, SonarQube token), run SonarQube in Docker and connect it |
| `docs/09-cicd-pipeline.md` | Create the pipeline job from SCM, explain each Jenkinsfile stage, trigger via Poll SCM or a GitHub webhook (with ngrok for a local Jenkins), follow one commit all the way to a running pod in dev and then prod, demonstrate a failing quality gate and an automatic rollback |
| `docs/10-monitoring.md` | Deploy Prometheus and Grafana, how scraping works with Actuator, import/use the dashboard, run load with a simple script and watch metrics and HPA react |
| `docs/11-troubleshooting.md` | Consolidated table: symptom → command to diagnose → fix |
| `docs/12-design-decisions.md` | ADR-style notes: H2 vs MySQL per profile, no Eureka/Config Server on Kubernetes, database-per-service with schemas, unique constraint + optimistic locking vs distributed locks, Kustomize vs Helm, OpenFeign vs RestClient, Spring Boot 3.5 (now past open-source support) vs 4.x and what the upgrade would involve |
| `docs/13-interview-prep.md` | 40+ interview questions across Java 21, Spring Boot, JPA, security, microservices, Docker, Kubernetes, Jenkins — each answered with reference to this codebase; plus a 2-minute verbal project walkthrough script |
| `docs/14-cv-bullets.md` | 4–6 CV bullet points describing ONLY what is actually implemented and working in this repo, with no invented metrics |

Also: a top-level `README.md` with badges placeholder, architecture diagram, quick start (3 commands), links to all guides, and seeded login credentials.

## Phases

1. **Plan** — modules, endpoints, data model, ER diagram. Wait for approval.
2. **Skeleton** — parent POM, five modules, profiles, Flyway, H2, health endpoints, Maven wrapper, `.gitignore`.
3. **Auth + Gateway** — users, login, JWT (RS256, JWKS), gateway routing and JWT validation, role-based access.
4. **Patient + Doctor services** — CRUD, schedules, slot generation, Redis cache, validation, ProblemDetail errors, tests.
5. **Appointment service** — all business rules above, OpenFeign + Resilience4j, idempotency, concurrency test, tests to 80%+.
6. **API docs + handover (last phase on the Mac)** — Swagger per service and via gateway, Postman collection, then the `PROGRESS.md` / `CLAUDE.md` handover and push to GitHub. *Everything after this runs on Linux.*
7. **Docker + Docker Compose** — Dockerfiles, compose with MySQL and Redis, verify the full booking flow in containers.
8. **Kubernetes** — Kind config, Kustomize base + overlays, deploy, verify through the Ingress, HPA, rollback test.
9. **Jenkins** — custom Jenkins image, Jenkinsfile, SonarQube, Trivy, deploy to dev/prod, smoke test, auto-rollback.
10. **Monitoring** — Prometheus, Grafana dashboard.
11. **Documentation** — all guides in `docs/`, README, then walk through `docs/01` → `docs/09` yourself on the actual setup and fix any step that does not work as written.

Optional, only if I ask later: Helm chart version of the manifests; Terraform for an AWS EKS deployment; an async notification-service with a message broker; upgrade to Spring Boot 4.
