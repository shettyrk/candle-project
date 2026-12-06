FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY src src
COPY build-runtime.sh .
RUN --mount=type=cache,id=glow-maven-repository,target=/root/.m2/repository,sharing=locked ./build-runtime.sh -DskipTests
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S store && adduser -S store -G store
WORKDIR /app
COPY --from=build --chown=store:store /src/target/runtime/ ./
USER store
EXPOSE 8080
ENTRYPOINT ["java","-XX:MaxRAMPercentage=75","-cp","store.jar:lib/*","com.glowandwick.Store"]
