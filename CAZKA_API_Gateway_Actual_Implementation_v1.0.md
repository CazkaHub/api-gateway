# CAZKA — API Gateway Actual Implementation (v1.0)

## 1. Service Identity & Runtime Baseline
- **Service Name**: `api-gateway`
- **Root Package**: `com.cazka.gateway`
- **Default Port**: `8081` (configured in `Infrastructure/config/api-gateway.yml`)
- **Stack**: Java 25 (`-Dmaven.compiler.release=23` locally on JDK 23), Spring Boot `4.1.1`, Spring Cloud `2025.1.5`, **Spring Cloud Gateway Server WebMVC (`5.0.5`)**, Virtual Threads enabled (`spring.threads.virtual.enabled: true`), Spring Security (stateless RS256 edge JWT verification via Nimbus JOSE + JWT), Spotless Google Java Format AOSP (`3.11.0`).
- **Database**: **Stateless — ZERO PostgreSQL/JPA connections.**
- **Config Server Profiles**: `jwt`, `observability` (YAML list in `src/main/resources/application.yml`, importing `configserver:${CAZKA_CONFIG_SERVER_URI:http://localhost:8888}`).
- **Logging**: Dual-mode `logback-spring.xml` — plain text console for local (`!prod & !aws`) and JSON `LogstashEncoder` for deploy (`prod,aws`), with `X-Request-Id` MDC correlation.

## 2. Public Route Table & Precedence (`GatewayRouteConfiguration`)
Routes are evaluated strictly in registration order to resolve overlapping prefixes without altering public API paths:

| Precedence | Route ID | Method & Path | Target Service (Config Property) | Edge Auth |
| :-: | :--- | :--- | :--- | :--- |
| 1 | `auth-routes` | `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh` | `auth-service` (`8083`) | Public |
| 1 | `auth-routes` | `POST /api/v1/auth/logout`, `GET /api/v1/auth/me` | `auth-service` (`8083`) | Protected (RS256 JWT) |
| 2 | `core-locker-routes` *(Conflict A)* | `POST /api/v1/lockers/{lockerId}/manual-unlock`, `PATCH /api/v1/lockers/{lockerId}/service-status` | `core-service` (`8086`) | Protected |
| 3 | `session-realtime-states-route` *(Conflict B)* | `GET /api/v1/stations/{stationId}/realtime-states` | `session-service` (`8087`) | Protected |
| 4 | `registry-routes` | `GET/POST /api/v1/stations`, `PATCH /api/v1/stations/{id}`, `GET/POST /api/v1/stations/{id}/lockers`, `POST /api/v1/lockers/{id}/replace-device`, `PATCH /api/v1/lockers/{id}`, `POST /api/v1/devices/{id}/revoke`, `GET /api/v1/registry/audit-logs` | `device-registry-service` (`8082`) | Protected |
| 5 | `billing-routes` | `GET /api/v1/tariffs/active`, `GET /api/v1/tariffs/history`, `POST /api/v1/tariffs` | `billing-service` (`8084`) | Protected |
| 6 | `card-routes` | `GET /api/v1/cards`, `POST /api/v1/cards`, `PATCH /api/v1/cards/{id}/status` | `card-service` (`8085`) | Protected |
| 7 | `session-routes` | `GET /api/v1/sessions`, `GET /api/v1/sessions/export-csv` *(CSV passthrough)*, `GET /api/v1/sessions/{id}` | `session-service` (`8087`) | Protected |
| 8 | `telemetry-routes` | `GET /api/v1/telemetry/sessions/{id}/power-curve` | `telemetry-service` (`8088`) | Protected |
| 9 | `analytics-routes` | `GET /api/v1/analytics/realtime-overview`, `period-summary`, `trends`, `utilization` | `analytics-service` (`8089`) | Protected |

### Explicitly Blocked / Unrouted Paths (`404 ERR_NOT_FOUND`)
- `/internal/v1/**` (internal service-to-service APIs are never exposed publicly)
- `API-CRD-03` (`/api/v1/cards/{id}/topup`) — dropped
- `API-TEL-02/03` (`/api/v1/telemetry/thresholds`) — dropped

## 3. Edge Security, Headers, CORS, and Error Handling
- **Edge RS256 JWT (`EdgeJwtAuthenticationFilter`)**: Validates signature, issuer, expiry (`401 ERR_TOKEN_EXPIRED`), and required claims (`sub`, `username`, `role` in `OWNER`/`OPERATOR`). Original `Authorization` header is forwarded downstream so each owning service enforces fine-grained role & resource authorization.
- **Trusted Header Sanitization**: Every route strips client-supplied `X-User-Id`, `X-Username`, `X-User-Role`, and `X-Authenticated-User` before forwarding.
- **Correlation (`RequestIdFilterConfiguration`)**: Validates incoming `X-Request-Id` (or generates UUID), puts it in MDC, forwards to downstream, and echoes on HTTP response header.
- **CORS (`SecurityConfiguration`)**: Configured via `cazka.gateway.cors.*` (allowed origins, methods `GET/POST/PATCH/OPTIONS`, headers `Authorization/Content-Type/X-Request-Id/Accept`, exposed headers `X-Request-Id/Content-Disposition`); `OPTIONS` preflight permitted unauthenticated.
- **Safe Error Envelope (`GatewayExceptionHandler`)**: Maps `NoResourceFoundException` -> `404 ERR_NOT_FOUND`, downstream timeout -> `504 ERR_GATEWAY_TIMEOUT`, downstream unreachable -> `502 ERR_BAD_GATEWAY`, unexpected error -> `500 ERR_INTERNAL_SERVER` without leaking internal hostnames or stack traces.

## 4. Verification Summary
- **Maven & Spotless**: `mvnw.cmd -f api-gateway\pom.xml spotless:apply clean verify "-Dmaven.compiler.release=23"` -> **BUILD SUCCESS** (6/6 tests PASS with embedded downstream HTTP servers verifying routing precedence, JWT auth, forged header stripping, CSV passthrough, CORS preflight, and 404 isolation).
- **Config Server**: `mvnw.cmd -f Infrastructure\pom.xml test "-Dmaven.compiler.release=23"` -> **2/2 PASS**.
- **Hygiene Scan**: Clean (0 prohibited code constructs).
