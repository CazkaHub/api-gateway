# CAZKA — API Gateway Actual Implementation (v1.0)

## 1. Service Identity & Runtime Baseline

- **Service Name:** `api-gateway`
- **Root Package:** `com.cazka.gateway`
- **Default Port:** `8081` (`server.port: ${CAZKA_SERVER_PORT:8081}`, centrally managed in `infrastructure/config/api-gateway.yml`)
- **Stack:** Java 25, Spring Boot `4.1.1`, Spring Cloud `2025.1.5`, **Spring Cloud Gateway Server WebMVC (`5.0.5`)**, Virtual Threads enabled (`spring.threads.virtual.enabled: true`), Spring Security (stateless RS256 edge JWT verification via Nimbus JOSE + JWT `10.0.2`), Project Lombok (`@Getter`, `@Setter`, `@AllArgsConstructor`, `@RequiredArgsConstructor`, `@Slf4j`), Spotless Google Java Format AOSP (`3.11.0`).
- **Database:** **Stateless — ZERO PostgreSQL/JPA connections.**
- **Config Server Profiles:** `jwt`, `observability` (imported from `configserver:${CAZKA_CONFIG_SERVER_URI:http://localhost:8888}` with fail-fast and connect/read timeout controls matching `auth-service`).
- **Observability:** Micrometer OTLP metrics (`micrometer-registry-otlp`), OpenTelemetry tracing (`micrometer-tracing-bridge-otel`, `opentelemetry-exporter-otlp`), custom `GatewayMetrics` (`cazka.gateway.*`), structured `GatewayRequestLoggingFilter`, and dual-mode `logback-spring.xml` toggled via `CAZKA_LOG_JSON_ENABLED` with UTC+7 (`Asia/Jakarta`) timestamps matching `auth-service` and `infrastructure`.
- **Container Standard:** Multi-stage layered Spring Boot JAR on `eclipse-temurin:25-jre-alpine`, non-root user `cazka:10001`, `Asia/Jakarta` JVM timezone, and readiness `HEALTHCHECK` on `/actuator/health/readiness`.

---

## 2. Public Route Table & Precedence (`PublicRouteCatalog` & `GatewayRouteConfiguration`)

Routes are defined once in [`PublicRouteCatalog`](./src/main/java/com/cazka/gateway/routing/PublicRouteCatalog.java) and registered in strict order by [`GatewayRouteConfiguration`](./src/main/java/com/cazka/gateway/config/GatewayRouteConfiguration.java). Public API paths remain clean resource-oriented `/api/v1/...` routes without microservice-name prefixes, and overlapping prefixes are resolved deterministically:

| Precedence | Route ID | Method & Path | Target Service (Config Property) | Edge Auth |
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

- `/internal/**` (including `/internal/v1/**`): Enforced via two independent layers—(1) startup invariant validation in `PublicRouteCatalog` ensuring every registered route starts with `/api/v1/` and none starts with `/internal/`, and (2) `InternalPathBlockingFilter` (`@Order(Ordered.HIGHEST_PRECEDENCE + 20)`) intercepting any normalized `/internal` or `/internal/**` request (regardless of method, casing, duplicate slashes, or authentication state) and returning `404 ERR_NOT_FOUND` while incrementing `cazka.gateway.internal.blocked`.
- `API-CRD-03` (`POST /api/v1/cards/{cardId}/topup`) — dropped.
- `API-TEL-02` / `API-TEL-03` (`/api/v1/telemetry/thresholds`) — dropped.

---

## 3. Edge Security, Headers, Timeouts, CORS & Error Handling

- **Edge RS256 JWT (`RsaJwtVerifier` & `EdgeJwtAuthenticationFilter`):** Validates RS256 algorithm, RSA signature, issuer, expiration (via injected `Clock`), and required claims (`sub`, `username`, `role` in `OWNER`/`OPERATOR`). Logs structured `WARN` events and increments `cazka.gateway.auth.rejected` on failures without logging tokens. Forwards original `Authorization` headers downstream so each owning service enforces fine-grained role and resource authorization.
- **Trusted Header Sanitization (`GatewayHeaders` & `GatewayRouteConfiguration`):** Strips client-supplied `X-User-Id`, `X-Username`, `X-User-Role`, `X-Authenticated-User`, `X-Authenticated-User-Id`, and `X-Authenticated-User-Role` before forwarding.
- **Downstream HTTP Timeouts (`GatewayRouteConfiguration`):** Exposes a `ClientHttpRequestFactory` (`JdkClientHttpRequestFactory`) configured from `cazka.gateway.http.connect-timeout-ms` and `cazka.gateway.http.read-timeout-ms`, consumed directly by Spring Cloud Gateway Server WebMVC's `ProxyExchange`.
- **Correlation & Access Logging (`GatewayRequestLoggingFilter`):** Runs at `Ordered.HIGHEST_PRECEDENCE + 10` (after Micrometer Observation sets `traceId`/`spanId`). Validates/generates `X-Request-Id`, attaches MDC fields (`requestId`, `operation`, `routeId`, `downstreamService`, `clientIp`, `httpMethod`, `httpPath`, `httpStatus`, `durationMs`, `outcome`), forwards `X-Request-Id` downstream, echoes it on HTTP responses, and records `cazka.gateway.requests` while excluding `/actuator/**` and `/error`.
- **CORS & Actuator Policy (`SecurityConfiguration`):** Configured via `cazka.gateway.cors.*`; `OPTIONS` preflight, `/actuator/health/**`, and `/actuator/info` are permitted unauthenticated, while `/actuator/**` (such as `/actuator/metrics`) requires a valid JWT.
- **Safe Error Envelope (`GatewayExceptionHandler`):** Maps `NoResourceFoundException` → `404 ERR_NOT_FOUND`, downstream `SocketTimeoutException`/`HttpTimeoutException` → `504 ERR_GATEWAY_TIMEOUT`, unreachable downstream `ResourceAccessException` → `502 ERR_BAD_GATEWAY`, and unhandled exceptions → `500 ERR_INTERNAL_SERVER` in English without leaking internal hostnames or stack traces, while recording `cazka.gateway.downstream.errors`.

---

## 4. Verification Summary

- **Maven & Spotless:** `.\mvnw.cmd spotless:apply clean verify` → **BUILD SUCCESS** (19/19 Java files Spotless-clean, **15/15 tests PASS** across `ApiGatewayApplicationTests`, `ApiGatewayIntegrationTest`, `PublicRouteCatalogTest`, and `GatewayRequestLoggingFilterTest`).
- **Coverage Verified:** Routing precedence (Conflicts A & B, `export-csv`, Device Registry history & audit aliases), RS256 JWT rejection/expiration, forged identity header stripping (including `X-Authenticated-User-Id`/`X-Authenticated-User-Role`), authenticated & unauthenticated `/internal/**` blocking, dropped endpoint `404` isolation, CSV passthrough headers, CORS preflight, `502`/`504` downstream failure envelopes, and Actuator/Micrometer observability endpoints.
