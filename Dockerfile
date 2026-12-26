# syntax=docker/dockerfile:1
# Builds the jar inside Docker, so `docker build` and `docker compose up --build` need no local Java or Maven.
# The Maven cache mount keeps downloaded dependencies between builds on the same machine.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 \
    mvn --batch-mode --no-transfer-progress -DskipTests package \
    && cp target/folio-market-feed-svc-*.jar /build/app.jar

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app

COPY --from=build /build/app.jar app.jar
# NSE and NASDAQ symbol files are downloaded here (./data/nse, ./data/us). Compose and Kubernetes mount a volume.
RUN mkdir -p /app/data && chown 10001:10001 /app/data
EXPOSE 8082

# A normal user without rights over the container, and at most half of the container's memory for the heap (the rest is for
# classes, threads and buffers). Out of memory ends the process, so it is started again instead of limping on.
USER 10001:10001
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
