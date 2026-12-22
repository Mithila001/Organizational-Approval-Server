ARG OAS_JDK_IMAGE=eclipse-temurin:25-jdk
ARG OAS_JRE_IMAGE=eclipse-temurin:25-jre
FROM ${OAS_JDK_IMAGE} AS build
WORKDIR /build
COPY .mvn/wrapper/maven-wrapper.properties .mvn/wrapper/
COPY --chmod=0755 mvnw ./
RUN --mount=type=cache,id=oas-maven,target=/root/.m2,sharing=locked \
    ./mvnw --version
COPY pom.xml ./
COPY src/main src/main
ARG OAS_REFRESH_DEPENDENCIES=false
RUN --mount=type=cache,id=oas-maven,target=/root/.m2,sharing=locked \
    if [ "$OAS_REFRESH_DEPENDENCIES" = true ]; then rm -rf /root/.m2/repository; fi \
    && ./mvnw -B -ntp -Dmaven.test.skip=true package

FROM ${OAS_JRE_IMAGE}
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 oas && useradd --system --uid 10001 --gid oas --create-home oas && mkdir -p /app/storage/media /app/storage/logs && chown -R oas:oas /app
WORKDIR /app
COPY --from=build --chown=oas:oas /build/target/*.jar /app/server.jar
USER oas
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/server.jar"]
