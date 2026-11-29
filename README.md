# CAZKA API Gateway (`api-gateway`)

Single public HTTP entry point (port `8081`) for `cazka-dashboard` built with Spring Cloud Gateway Server WebMVC.

## Responsibilities
- Routes all active public `/api/v1/**` endpoints to their owning microservices with strict route precedence (`/lockers/*/manual-unlock`, `/lockers/*/service-status`, `/stations/*/realtime-states`).
- Enforces edge RS256 JWT authentication on protected routes while allowing `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, and CORS `OPTIONS` preflight unauthenticated.
- Strips untrusted client identity headers (`X-User-Id`, `X-Username`, `X-User-Role`, `X-Authenticated-User`) before forwarding.
- Generates/propagates `X-Request-Id` on every request and response.
- Blocks `/internal/v1/**` and dropped endpoints (`API-CRD-03`, `API-TEL-02/03`) with `404 ERR_NOT_FOUND`.
- Stateless: zero PostgreSQL/JPA connections.

## Build & Verify
```powershell
.\mvnw.cmd spotless:apply clean verify "-Dmaven.compiler.release=23"
```
