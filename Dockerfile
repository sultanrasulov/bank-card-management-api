# Two stages: the build needs a JDK and Maven's cache, the image only a JRE and the application.

FROM eclipse-temurin:21.0.13.1_2-jdk-alpine@sha256:c07bb82e004a166b5d3d63b84ad70e2e822f228505e2e0c0b8dfdc2890d22f13 AS build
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

FROM eclipse-temurin:21.0.13.1_2-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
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
