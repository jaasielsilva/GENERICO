# syntax=docker/dockerfile:1
FROM maven:3.10.2-eclipse-temurin-27 AS build
WORKDIR /build
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre
# Aplica correcoes de seguranca do sistema publicadas depois da imagem base.
# Tambem remove o binario "pebble" da imagem base: esta aplicacao nao o usa (menos superficie de ataque).
RUN apt-get update && apt-get -y upgrade && apt-get clean && rm -rf /var/lib/apt/lists/* && rm -f /usr/bin/pebble
RUN useradd --system --uid 10001 --no-create-home appuser
WORKDIR /app
COPY --from=build /build/target/app.jar app.jar
USER appuser
EXPOSE 8080
# Liveness do Actuator. No perfil prod ele fica na porta interna MANAGEMENT_PORT (8081).
HEALTHCHECK --interval=30s --timeout=3s --start-period=60s --retries=3 \
  CMD curl -fsS "http://127.0.0.1:${MANAGEMENT_PORT:-8080}/actuator/health/liveness" || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
