FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /src
COPY pom.xml .
COPY src src
COPY build-runtime.sh .
# Optional Maven Central mirror. CI sets it because Central rate-limits GitHub
# runners; left empty, builds download from Central as usual.
ARG MAVEN_MIRROR=
RUN --mount=type=cache,id=glow-maven-repository,target=/root/.m2/repository,sharing=locked \
    set -eu; \
    if [ -n "$MAVEN_MIRROR" ]; then \
      printf '<settings><mirrors><mirror><id>build-mirror</id><mirrorOf>central</mirrorOf><url>%s</url></mirror></mirrors></settings>' "$MAVEN_MIRROR" > /tmp/settings.xml; \
      set -- -s /tmp/settings.xml; \
    fi; \
    ./build-runtime.sh -DskipTests "$@"
FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S store && adduser -S store -G store
WORKDIR /app
COPY --from=build --chown=store:store /src/target/runtime/ ./
USER store
EXPOSE 8080
ENTRYPOINT ["java","-XX:MaxRAMPercentage=75","-cp","store.jar:lib/*","com.glowandwick.Store"]
