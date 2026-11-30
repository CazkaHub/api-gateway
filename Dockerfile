# ==============================================================================
# Stage 1: Build & Extract Spring Boot Layered JAR
# ==============================================================================
FROM eclipse-temurin:25-jdk-alpine AS builder

WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B

COPY src/ src/
RUN ./mvnw package -DskipTests -B && \
    java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination extracted

# ==============================================================================
# Stage 2: Minimal Runtime Container (Alpine JRE 25 + Non-Root User)
# ==============================================================================
FROM eclipse-temurin:25-jre-alpine AS runtime

WORKDIR /app

RUN addgroup -S -g 10001 cazka && \
    adduser -S -u 10001 -G cazka cazka && \
    mkdir -p /tmp && \
    chown -R cazka:cazka /app /tmp

COPY --from=builder --chown=cazka:cazka /workspace/extracted/dependencies/ ./
COPY --from=builder --chown=cazka:cazka /workspace/extracted/spring-boot-loader/ ./
COPY --from=builder --chown=cazka:cazka /workspace/extracted/snapshot-dependencies/ ./
COPY --from=builder --chown=cazka:cazka /workspace/extracted/application/ ./

ENV JAVA_TOOL_OPTIONS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom -Duser.timezone=Asia/Jakarta"

USER cazka:cazka

EXPOSE 8081

HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
    CMD wget --no-verbose --tries=1 --spider http://localhost:${CAZKA_SERVER_PORT:-8081}/actuator/health/readiness || exit 1

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
