
# ---- Stage 1: Build ----
FROM maven:3.9-eclipse-temurin-21-alpine AS build
WORKDIR /app

# Resolve dependencies first so they get cached as their own layer.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

# Copy sources and build the shaded JAR.
COPY src ./src
RUN mvn -B -q -DskipTests package

# ---- Stage 2: Run ----
FROM eclipse-temurin:21-jre-alpine AS run
WORKDIR /app

COPY --from=build /app/target/detectionSystem-1.0-SNAPSHOT-all.jar /app/app.jar

# Default runtime paths inside the container. Override via docker-compose.yml.
# Cache mode is intentionally NOT set here: it is always passed as a CLI flag at run time and falls back to default otherwise
ENV DATASET_DIR=/data \
    RESULTS_DIR=/results