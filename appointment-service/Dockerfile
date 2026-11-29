# syntax=docker/dockerfile:1
# Build from the REPOSITORY ROOT (the build needs the parent pom and the Maven wrapper):
#   docker build -f appointment-service/Dockerfile -t hospital/appointment-service:local .

# ---------- Stage 1: build the jar and split it into layers ----------
FROM eclipse-temurin:21-jdk AS build
# unzip: the Maven wrapper verifies the SHA-256 of the pinned *.zip; without unzip it silently
# downloads the .tar.gz instead, whose checksum does not match, and the build fails.
RUN apt-get update \
 && apt-get install -y --no-install-recommends unzip \
 && rm -rf /var/lib/apt/lists/*
WORKDIR /workspace

# Maven wrapper + every pom first. The parent pom lists all five modules, so the reactor needs all
# their poms even when it builds only one (-pl). Source changes do not invalidate these layers.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY api-gateway/pom.xml api-gateway/
COPY auth-service/pom.xml auth-service/
COPY patient-service/pom.xml patient-service/
COPY doctor-service/pom.xml doctor-service/
COPY appointment-service/pom.xml appointment-service/

COPY appointment-service/src/ appointment-service/src/

# Tests already ran in CI (./mvnw clean verify); the image build only packages.
# The cache mount keeps ~/.m2 between builds (dependencies are downloaded once per machine);
# "locked" makes parallel builds take turns instead of writing the same files at once.
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    ./mvnw -B -ntp -pl appointment-service -am package -DskipTests \
 && java -Djarmode=tools -jar appointment-service/target/appointment-service-*.jar extract --layers --launcher --destination /workspace/extracted

# ---------- Stage 2: small runtime image (JRE only, no Maven, no sources) ----------
FROM eclipse-temurin:21-jre
# Non-root user with a fixed id, so Kubernetes can enforce runAsNonRoot / runAsUser.
RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app
WORKDIR /app

# Least-often-changed layer first: a code change only rebuilds/pushes the small 'application' layer.
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

USER 10001:10001
EXPOSE 8084
# Heap = 75 % of the container memory limit (default would be 25 %). Extra flags: JAVA_TOOL_OPTIONS.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "org.springframework.boot.loader.launch.JarLauncher"]
