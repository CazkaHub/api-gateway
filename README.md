# CAZKA API Gateway (`api-gateway`)

CAZKA API Gateway is a stateless **Spring Boot 4.1** / **Java 25** edge proxy built with **Spring Cloud Gateway Server WebMVC**. It acts as the single public HTTP entry point (port `8081`) for `cazka-dashboard`, forwarding allowlisted public `/api/v1/**` endpoints to their owning CAZKA microservices, enforcing edge **RS256 JWT** authentication, blocking all internal `/internal/**` service-to-service endpoints, managing central CORS and `X-Request-Id` correlation, and emitting standardized structured logs, metrics, and traces.

> **Core Logic & Functional Baseline:** All routing rules, public API contracts, edge security boundaries, and non-goals follow [`CAZKA_API_Gateway_PRD_v0.1.md`](./CAZKA_API_Gateway_PRD_v0.1.md). For the full as-built technical specification, see [`CAZKA_API_Gateway_Actual_Implementation_v1.0.md`](./CAZKA_API_Gateway_Actual_Implementation_v1.0.md).

---

## Tech Stack

- **Runtime:** Java 25 (Virtual Threads enabled)
- **Framework:** Spring Boot `4.1.1`, Spring Cloud Gateway Server WebMVC (`2025.1.5`), Spring Cloud Config Client
- **Database:** Stateless — zero PostgreSQL/JPA connections and no business persistence
- **Security:** Spring Security (stateless), RS256 edge JWT verification (`Nimbus JOSE + JWT 10.0.2`), untrusted client identity header stripping, explicit `/internal/**` blocking guard, central CORS
- **Observability:** Spring Boot Actuator, Micrometer + OTLP Metrics & OpenTelemetry Tracing, Logback + Logstash JSON Encoder (`8.1`) aligned with the CAZKA `auth-service` and `infrastructure` observability standard
- **Code Generation & Formatting:** Project Lombok, Spotless (`google-java-format` AOSP style)

---

## How Gateway Routing Works (Public `/api/v1/...` vs. Service Prefixes)

CAZKA API Gateway intentionally exposes **clean, resource-oriented `/api/v1/...` paths directly**—without adding microservice-name prefixes such as `/auth/api/v1/...` or `/registry/api/v1/...`:

- **Decoupled from internal service topology:** `cazka-dashboard` calls one unified public base URL (`http://<gateway>:8081/api/v1/...`) without needing to know which microservice owns each sub-resource (for example, `GET /api/v1/stations/{stationId}/lockers` is served by `device-registry-service`, while `GET /api/v1/stations/{stationId}/realtime-states` is served by `session-service`).
- **Explicit method + path allowlisting (no blind wildcard forwarding):** Every active public endpoint is explicitly declared in [`PublicRouteCatalog`](./src/main/java/com/cazka/gateway/routing/PublicRouteCatalog.java) with its HTTP method, path template, API ID, and owning service. Requests are forwarded with their public path, query string, and payload intact.
- **Deterministic route precedence:** Overlapping resource families are ordered explicitly so specific routes always win over broader resource routes:
  - **Conflict A (`/api/v1/lockers/**`):** `core-service` (`POST /api/v1/lockers/{lockerId}/manual-unlock`, `PATCH /api/v1/lockers/{lockerId}/service-status`) is evaluated **before** `device-registry-service` locker routes (`PATCH /api/v1/lockers/{lockerId}`, `POST /api/v1/lockers/{lockerId}/replace-device`, `GET /api/v1/lockers/{lockerId}/devices-history`).
  - **Conflict B (`/api/v1/stations/**`):** `session-service` (`GET /api/v1/stations/{stationId}/realtime-states`) is evaluated **before** `device-registry-service` station routes.
- **Strict internal API isolation (defense-in-depth):** Service-to-service endpoints under `/internal/**` (such as `/internal/v1/devices/{deviceId}/context`, `/internal/v1/lockers/{lockerId}/context`, and `/internal/v1/lockers/{lockerId}/service-status`) are **never** exposed through the gateway:
  1. [`PublicRouteCatalog`](./src/main/java/com/cazka/gateway/routing/PublicRouteCatalog.java) enforces a startup invariant asserting every registered route starts with `/api/v1/` and zero routes target `/internal/`.
  2. [`InternalPathBlockingFilter`](./src/main/java/com/cazka/gateway/security/InternalPathBlockingFilter.java) intercepts any request targeting `/internal/**` (regardless of HTTP method, authentication state, casing, or duplicate slashes), records a `cazka.gateway.internal.blocked` metric and structured `WARN` log, and immediately returns `404 ERR_NOT_FOUND` without touching any downstream service.

---

## Architecture Overview

| Package / Path | Responsibility |
|---|---|
| [`src/main/java/com/cazka/gateway/routing/`](./src/main/java/com/cazka/gateway/routing) | Authoritative, ordered public route catalog (`PublicRouteCatalog`) with startup invariants and low-cardinality route resolution for observability. |
| [`src/main/java/com/cazka/gateway/config/`](./src/main/java/com/cazka/gateway/config) | Externalized Lombok-backed properties (`GatewayProperties`), Spring Cloud Gateway route & downstream timeout registration (`GatewayRouteConfiguration`), and stateless Spring Security / CORS setup (`SecurityConfiguration`). |
| [`src/main/java/com/cazka/gateway/security/`](./src/main/java/com/cazka/gateway/security) | Edge RS256 JWT verification (`RsaJwtVerifier`, `JwtPrincipal`, `EdgeJwtAuthenticationFilter`) and explicit `/internal/**` blocking guard (`InternalPathBlockingFilter`). |
| [`src/main/java/com/cazka/gateway/observability/`](./src/main/java/com/cazka/gateway/observability) | Request correlation, `X-Request-Id` propagation, structured MDC access logging (`GatewayRequestLoggingFilter`), and custom Micrometer metrics (`GatewayMetrics`). |
| [`src/main/java/com/cazka/gateway/common/`](./src/main/java/com/cazka/gateway/common) | Safe gateway error mapping (`GatewayExceptionHandler`), standard error envelope DTO (`ApiErrorResponse`), and centralized header constants (`GatewayHeaders`). |

---

## Public Route Table & Precedence

| Precedence | Route ID | Method & Public Path | Downstream Service | Edge Auth |
|---:|---|---|---|---|
| 1 | `auth-routes` | `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh` | `auth-service` (`8083`) | Public |
| 1 | `auth-routes` | `POST /api/v1/auth/logout`, `GET /api/v1/auth/me` | `auth-service` (`8083`) | Protected (RS256 JWT) |
| 2 | `core-locker-routes` *(Conflict A)* | `POST /api/v1/lockers/{lockerId}/manual-unlock`, `PATCH /api/v1/lockers/{lockerId}/service-status` | `core-service` (`8086`) | Protected |
| 3 | `session-realtime-states-route` *(Conflict B)* | `GET /api/v1/stations/{stationId}/realtime-states` | `session-service` (`8087`) | Protected |
| 4 | `registry-routes` | `GET/POST /api/v1/stations`, `PATCH /api/v1/stations/{stationId}`, `GET/POST /api/v1/stations/{stationId}/lockers`, `POST /api/v1/lockers/{lockerId}/replace-device`, `PATCH /api/v1/lockers/{lockerId}`, `GET /api/v1/lockers/{lockerId}/devices-history`, `POST /api/v1/devices/{deviceId}/revoke`, `GET /api/v1/registry/audit-logs`, `GET /api/v1/device-registry/audit-logs` | `device-registry-service` (`8082`) | Protected |
| 5 | `billing-routes` | `GET /api/v1/tariffs/active`, `GET /api/v1/tariffs/history`, `POST /api/v1/tariffs` | `billing-service` (`8084`) | Protected |
| 6 | `card-routes` | `GET /api/v1/cards`, `POST /api/v1/cards`, `PATCH /api/v1/cards/{cardId}/status` | `card-service` (`8085`) | Protected |
| 7 | `session-routes` | `GET /api/v1/sessions`, `GET /api/v1/sessions/export-csv` *(CSV passthrough)*, `GET /api/v1/sessions/{sessionId}` | `session-service` (`8087`) | Protected |
| 8 | `telemetry-routes` | `GET /api/v1/telemetry/sessions/{sessionId}/power-curve` | `telemetry-service` (`8088`) | Protected |
| 9 | `analytics-routes` | `GET /api/v1/analytics/realtime-overview`, `period-summary`, `trends`, `utilization` | `analytics-service` (`8089`) | Protected |

### Explicitly Blocked & Unrouted Paths (`404 ERR_NOT_FOUND`)

- `/internal/**` (including `/internal/v1/**` — internal service-to-service APIs are blocked at the edge)
- `API-CRD-03` (`POST /api/v1/cards/{cardId}/topup`) — dropped
- `API-TEL-02` / `API-TEL-03` (`/api/v1/telemetry/thresholds`) — dropped

### Gateway-Generated Error Codes

Downstream domain errors (`4xx`/`5xx`) are relayed unchanged. Failures originating at the gateway edge use the standard CAZKA `ApiErrorResponse` envelope:

| HTTP Status | Error Code | Condition |
|---:|---|---|
| `401` | `ERR_UNAUTHORIZED` | Missing, malformed, or invalid bearer access JWT on a protected route. |
| `401` | `ERR_TOKEN_EXPIRED` | Expired RS256 bearer access JWT. |
| `403` | `ERR_FORBIDDEN_ROLE` | Access denied by gateway security chain. |
| `404` | `ERR_NOT_FOUND` | Unknown path, dropped endpoint, or blocked `/internal/**` request. |
| `502` | `ERR_BAD_GATEWAY` | Downstream microservice is unreachable (connection refused / transport error). |
| `504` | `ERR_GATEWAY_TIMEOUT` | Downstream microservice exceeded configured read/connect timeout. |
| `500` | `ERR_INTERNAL_SERVER` | Unexpected internal error inside the API Gateway. |

---

## Security Model

- **Edge RS256 JWT Verification:** Protected `/api/v1/**` routes (and sensitive `/actuator/**` endpoints such as `/actuator/metrics`) require a valid RS256 access token signed by `auth-service` (`iss`, signature, `exp`, `sub`, `username`, and `role` in `OWNER`/`OPERATOR`). Public health probes (`/actuator/health/**`, `/actuator/info`), CORS `OPTIONS` preflight requests, `POST /api/v1/auth/login`, and `POST /api/v1/auth/refresh` remain unauthenticated.
- **Downstream Authorization Boundary:** The gateway forwards the original `Authorization` bearer token downstream so each owning microservice remains authoritative for role and resource-level authorization.
- **Untrusted Identity Header Stripping:** Every route removes client-supplied `X-User-Id`, `X-Username`, `X-User-Role`, `X-Authenticated-User`, `X-Authenticated-User-Id`, and `X-Authenticated-User-Role` headers prior to forwarding.
- **Secret Protection:** The gateway only receives the RSA **public** verification key via Spring Cloud Config Server (`infrastructure`) and never holds signing private keys or calls AWS Secrets Manager directly.

---

## Configuration & Spring Cloud Config Integration

Shared configuration profiles are managed centrally in the `infrastructure` repository (Spring Cloud Config Server) and imported at startup:

- **Active Profiles:** `jwt`, `observability`
  - `jwt` (`application-jwt.yml`) — RS256 issuer and RSA public verification key.
  - `observability` (`application-observability.yml`) — Java virtual threads, Jackson UTC serialization, CloudWatch conventions, Actuator exposure, and Micrometer/OpenTelemetry OTLP export.
- **Service-Specific Config (`config/api-gateway.yml`):** Port `8081`, downstream service target URIs, HTTP connect/read timeouts, and CORS allowlists.
- **Bootstrap (`src/main/resources/application.yml`):** Application name `api-gateway`, Config Server import URI, and fail-fast/timeout controls.

---

## Logging & Metrics (Observability)

API Gateway follows the **exact observability standard** established by `auth-service` and `infrastructure` so logs, metrics, and traces are uniform across the CAZKA platform.

### Toggle JSON vs. Plain Console Logging

Logback output format (`src/main/resources/logback-spring.xml`) is controlled by `CAZKA_LOG_JSON_ENABLED` (`cazka.logging.json.enabled`, default `true`):

- `CAZKA_LOG_JSON_ENABLED=true` — Emits structured **UTC+7 (`Asia/Jakarta`)** JSON logs via `LogstashEncoder` containing `service: "api-gateway"`, `environment`, and an allowlist of safe MDC correlation fields (`requestId`, `traceId`, `spanId`, `operation`, `routeId`, `downstreamService`, `clientApp`, `clientIp`, `httpMethod`, `httpPath`, `httpStatus`, `durationMs`, `outcome`, `errorCode`, `userId`, `deviceId`, `stationId`, `lockerId`, `sessionId`). Recommended for container and Amazon CloudWatch deployments.
- `CAZKA_LOG_JSON_ENABLED=false` — Emits human-readable Spring Boot console logs with UTC+7 (`Asia/Jakarta`) timestamps. Recommended for local development.

### Request Access Logging & Correlation

`GatewayRequestLoggingFilter` runs at `Ordered.HIGHEST_PRECEDENCE + 10` (after Spring's observation filter populates `traceId`/`spanId` and before `InternalPathBlockingFilter` and Spring Security):

- Validates incoming `X-Request-Id` (or generates a UUID if absent/unsafe), binds it to MDC (`requestId`), forwards it downstream, and echoes it in the HTTP response header without modifying JSON bodies.
- Resolves every request against `PublicRouteCatalog` to emit low-cardinality `routeId`, `downstreamService`, `operation`, and sanitized `httpPath` templates.
- Logs every non-actuator request (`INFO` for `2xx`/`3xx`, `WARN` for `4xx`, `ERROR` for `5xx`/exceptions).
- Excludes `/actuator/**` and `/error` so container health probes do not pollute access logs or metrics.
- Never logs `Authorization` headers, JWTs, cookies, secrets, or request/response bodies.

### Micrometer Metrics & OTLP Export

Alongside standard JVM and Spring Boot HTTP metrics (`http.server.requests`), API Gateway publishes custom low-cardinality Micrometer meters exposed at `/actuator/metrics` (authenticated) and exported via OTLP (`http://localhost:4318/v1/metrics` and `/v1/traces` via the `observability` profile):

| Metric | Type | Tags | Description |
|---|---|---|---|
| `cazka.gateway.requests` | Timer | `route_id`, `downstream_service`, `method`, `status`, `outcome` | Count and latency of incoming HTTP requests handled by the gateway (excluding `/actuator/**`). |
| `cazka.gateway.auth.rejected` | Counter | `error_code` | Count of protected requests rejected during edge JWT authentication (`ERR_UNAUTHORIZED`, `ERR_TOKEN_EXPIRED`). |
| `cazka.gateway.internal.blocked` | Counter | `method` | Count of public gateway requests blocked for targeting `/internal/**`. |
| `cazka.gateway.downstream.errors` | Counter | `route_id`, `downstream_service`, `error_code` | Count of downstream transport timeouts (`ERR_GATEWAY_TIMEOUT`), unreachable upstreams (`ERR_BAD_GATEWAY`), or unexpected gateway failures. |

---

## Environment Variables

| Environment Variable | Required In Deployment | Default (Local) | Description |
|---|---|---|---|
| `CAZKA_SERVER_PORT` | No | `8081` | HTTP listen port for API Gateway. |
| `CAZKA_CONFIG_SERVER_URI` | Yes | `http://localhost:8888` | Base URI of the CAZKA Spring Cloud Config Server (`infrastructure`). |
| `CAZKA_CONFIG_FAIL_FAST` | No | `true` | Fails startup immediately if Config Server is unreachable. |
| `CAZKA_CONFIG_CONNECT_TIMEOUT_MS` | No | `2000` | HTTP connect timeout (ms) to Config Server. |
| `CAZKA_CONFIG_READ_TIMEOUT_MS` | No | `5000` | HTTP read timeout (ms) from Config Server. |
| `CAZKA_LOG_JSON_ENABLED` | No | `true` | Enables (`true`) or disables (`false`) Logback JSON console formatting. |
| `CAZKA_AUTH_SERVICE_URI` | Yes | `http://localhost:8083` | Downstream `auth-service` base URI. |
| `CAZKA_REGISTRY_SERVICE_URI` | Yes | `http://localhost:8082` | Downstream `device-registry-service` base URI. |
| `CAZKA_CORE_SERVICE_URI` | Yes | `http://localhost:8086` | Downstream `core-service` base URI. |
| `CAZKA_BILLING_SERVICE_URI` | Yes | `http://localhost:8084` | Downstream `billing-service` base URI. |
| `CAZKA_CARD_SERVICE_URI` | Yes | `http://localhost:8085` | Downstream `card-service` base URI. |
| `CAZKA_SESSION_SERVICE_URI` | Yes | `http://localhost:8087` | Downstream `session-service` base URI. |
| `CAZKA_TELEMETRY_SERVICE_URI` | Yes | `http://localhost:8088` | Downstream `telemetry-service` base URI. |
| `CAZKA_ANALYTICS_SERVICE_URI` | Yes | `http://localhost:8089` | Downstream `analytics-service` base URI. |
| `CAZKA_DASHBOARD_ORIGIN` | Yes | `http://localhost:3000` | Allowed CORS browser origin for `cazka-dashboard`. |
| `CAZKA_GATEWAY_CONNECT_TIMEOUT_MS` | No | `3000` | Downstream HTTP connect timeout (ms). |
| `CAZKA_GATEWAY_READ_TIMEOUT_MS` | No | `15000` | Downstream HTTP read timeout (ms). |

---

## Local Development & Verification

```bash
# Run locally with human-readable console logs (requires Config Server on localhost:8888)
CAZKA_LOG_JSON_ENABLED=false ./mvnw spring-boot:run

# Run full unit and integration test suite
./mvnw test

# Verify or apply Spotless Java code formatting (Google Java Format AOSP)
./mvnw spotless:check
./mvnw spotless:apply

# Full build verification (format check, compile, test, package)
./mvnw clean verify
```

Inspect health and readiness endpoints locally:

```bash
curl -s http://localhost:8081/actuator/health
curl -s http://localhost:8081/actuator/health/readiness
```

---

## Docker Build & Run

The [`Dockerfile`](./Dockerfile) uses a multi-stage build producing a layered Spring Boot JAR running on `eclipse-temurin:25-jre-alpine` as a non-root user (`cazka:10001`) with `-Duser.timezone=Asia/Jakarta` and a readiness `HEALTHCHECK`, matching the `auth-service` and `infrastructure` container standard.

```bash
# Build image
docker build -t cazka-api-gateway:latest .

# Run container connected to Config Server
docker run -d --name cazka-api-gateway -p 8081:8081 \
  -e CAZKA_CONFIG_SERVER_URI="http://cazka-config-server:8888" \
  -e CAZKA_CONFIG_FAIL_FAST="true" \
  -e CAZKA_LOG_JSON_ENABLED="true" \
  cazka-api-gateway:latest
```
