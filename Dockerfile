# syntax=docker/dockerfile:1
# Build: o contexto só tem pom.xml e src/main (ver .dockerignore). Os testes rodam fora da
# imagem (scripts/verificar.ps1, com PostgreSQL descartável), por isso -DskipTests aqui.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src/main ./src/main
RUN mvn -B -q -DskipTests package && cp target/jambu-api-*.jar /build/app.jar

# Runtime: só o JRE 21, usuário sem privilégios.
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S jambu && adduser -S -G jambu -H jambu
WORKDIR /app
COPY --from=build --chown=root:root /build/app.jar /app/app.jar
USER jambu

# prod: exige as variáveis obrigatórias (VerificacaoProducao) e confia só no proxy da plataforma.
# Heap em 60% da memória do contêiner (~300 MB em 512 MB); o resto fica para metaspace, threads e buffers.
ENV SPRING_PROFILES_ACTIVE=prod \
    JAMBU_BIND_ADDRESS=0.0.0.0 \
    PORT=8080 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080

# wget vem no busybox do Alpine. O Render ignora HEALTHCHECK e usa o caminho configurado no painel
# (/actuator/health); o Fly.io usa [[http_service.checks]] no fly.toml.
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD wget -q -O /dev/null "http://127.0.0.1:${PORT}/actuator/health" || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
