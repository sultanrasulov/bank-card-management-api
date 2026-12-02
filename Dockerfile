# Two stages: the build needs a JDK and Maven's cache, the image only a JRE and the application.

FROM eclipse-temurin:24.0.2_12-jdk-alpine@sha256:8fdbcb6bc6b846640cea7058e6eeb56c311fae4efaa506a213789134065c6b90 AS build
WORKDIR /build

# The wrapper and the POM first: a change of code alone downloads nothing again.
COPY mvnw pom.xml ./
COPY .mvn/ .mvn/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp dependency:go-offline

# The tests run in CI, not here, and are not even compiled.
COPY src/main/ src/main/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp package -Dmaven.test.skip=true \
    && java -Djarmode=tools -jar target/bank-card-management-api-*.jar \
        extract --layers --launcher --destination /extracted

FROM eclipse-temurin:24.0.2_12-jre-alpine@sha256:4044b6c87cb088885bcd0220f7dc7a8a4aab76577605fa471945d2e98270741f
# Alpine publishes its security fixes before the base image is rebuilt with them; the image takes
# them at build time, so a fix that exists never waits for the next base image.
RUN apk upgrade --no-cache
WORKDIR /app

# From the layer that changes least to the one that changes with every commit.
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./

# The JVM's default zone affects nothing; it is set so a stray reader still sees UTC.
ENV TZ=UTC
USER 65532:65532
EXPOSE 8080

# Exec form, so SIGTERM reaches the JVM and the service stops gracefully.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "org.springframework.boot.loader.launch.JarLauncher"]

# Last, since the revision changes with every commit.
ARG REVISION=unknown
LABEL org.opencontainers.image.source="https://github.com/sultanrasulov/bank-card-management-api" \
      org.opencontainers.image.revision="${REVISION}"
