FROM maven:3.9.9-eclipse-temurin-25 AS builder
WORKDIR /workspace
COPY pom.xml .
COPY mvnw .
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -DskipTests dependency:go-offline
COPY src src
RUN ./mvnw -B -DskipTests clean package

FROM eclipse-temurin:25-jre-alpine
WORKDIR /app
RUN addgroup -S cazka && adduser -S cazka -G cazka
COPY --from=builder /workspace/target/api-gateway-*.jar app.jar
USER cazka
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
