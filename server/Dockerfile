FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw
COPY src src
RUN ./mvnw -DskipTests package

FROM eclipse-temurin:25-jre
RUN groupadd --system oas && useradd --system --gid oas --create-home oas && mkdir -p /app/storage/media /app/storage/logs && chown -R oas:oas /app
WORKDIR /app
COPY --from=build --chown=oas:oas /build/target/*.jar /app/server.jar
USER oas
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/server.jar"]
