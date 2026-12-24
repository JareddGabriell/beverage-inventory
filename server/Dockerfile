# The server image of infra/docker-compose.yml (#70). It builds the
# application inside Docker, so the machine at the restaurant needs only
# Docker and a clone of the repository: no JDK, no Gradle.
#
# Build context: server/. Server/Dockerfile.dockerignore picks the files of
# this build; the .dockerignore of the context, made for
# src/main/docker/Dockerfile.jvm, sends only build/ and is not read here.
#
# LANDMINE: keep the runtime stage in step with src/main/docker/Dockerfile.jvm
# (same base image and Java options), and the build stage on the Java version
# of the CI server job (25).

FROM eclipse-temurin:25-jdk-noble AS build
WORKDIR /build
# The wrapper and the build files first, so the Gradle distribution and the
# dependencies stay in a cached layer while only the sources change.
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle gradle
COPY config config
RUN chmod +x gradlew && ./gradlew --no-daemon --console=plain dependencies > /dev/null
COPY src/main src/main
# quarkusBuild packages build/quarkus-app. The tests run in CI (server job),
# not here: the integration tests need Docker.
RUN ./gradlew --no-daemon --console=plain quarkusBuild

FROM registry.access.redhat.com/ubi10/openjdk-25-runtime:1.24
ENV LANGUAGE='en_US:en'
COPY --from=build --chown=185 /build/build/quarkus-app/lib/ /deployments/lib/
COPY --from=build --chown=185 /build/build/quarkus-app/*.jar /deployments/
COPY --from=build --chown=185 /build/build/quarkus-app/app/ /deployments/app/
COPY --from=build --chown=185 /build/build/quarkus-app/quarkus/ /deployments/quarkus/
EXPOSE 8080
USER 185
ENV JAVA_OPTS_APPEND="-Dquarkus.http.host=0.0.0.0 -Djava.util.logging.manager=org.jboss.logmanager.LogManager"
ENV JAVA_APP_JAR="/deployments/quarkus-run.jar"
ENTRYPOINT [ "/opt/jboss/container/java/run/run-java.sh" ]
