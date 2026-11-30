---
document_id: CAZKA-PRD-GW-001
title: CAZKA API Gateway Product Requirements Document
version: "0.1"
status: draft_for_review
language: en-US
last_updated: 2026-11-30
parent_document:
  document_id: CAZKA-PRD-GEN-ENG-001
  version: "1.1"
related_artifacts:
  - CAZKA_Individual_Repository_PRD_Template_v0.8.md
  - CAZKA_Auth_Service_PRD_v0.8.md
  - CAZKA_General_Engineering_PRD_v1.1.md
  - CAZKA_API_Schema
repository: api-gateway
component: API Gateway
technology: Spring Cloud Gateway
runtime_environment: development
port: pending_confirmation
audience:
  - CAZKA project team
  - Backend developers
  - Dashboard developers
  - Security reviewers
  - Integration Test contributors
  - AI assistants and coding agents
---

# CAZKA — API Gateway PRD

> This document defines the functional requirements, route map, edge security, request/trace propagation, CORS, timeout, resilience, error handling, and engineering implementation conventions for the `api-gateway` repository. The API Gateway serves as the single public HTTP entry point from `cazka-dashboard` to the CAZKA backend. It is derived from the General & Engineering PRD v1.1 and must be read alongside the CAZKA API Schema, Auth Service PRD, and provider service PRDs.

## Instructions for Contributors and AI Assistants

1. General & Engineering PRD v1.1 is the primary CAZKA baseline. This PRD must not alter approved product scope, business rules, or API contracts.
2. API Gateway uses Spring Cloud Gateway on Java 25, Spring Boot 4.1.1, Maven, and group ID `com.cazka`.
3. All public dashboard HTTP APIs are exposed exclusively through API Gateway. Backend microservices must never be exposed directly to public networks.
4. API Gateway performs edge authentication/token validation according to the agreed trust configuration. Role-based authorization, resource ownership, and business rules remain enforced by the owning domain service.
5. API Gateway owns no business tables, does not connect to the CAZKA database, and contains no database migrations.
6. Only public `/api/v1/**` routes may be exposed. Internal `/internal/v1/**` APIs must never be exposed through the public gateway.
7. AWS IoT MQTT traffic does not traverse the HTTP API Gateway. MQTT remains on AWS IoT Core and the designated backend IoT path.
8. Preserve HTTP method, path, API ID, response envelope, downstream error codes, and `idempotencyKey` per the API Schema. Do not introduce new business APIs inside the Gateway.
9. Dropped endpoints (`API-TEL-02`, `API-TEL-03`, `API-CRD-03`, and `INT-SES-04`) must never be published or routed as active features.
10. `X-Request-Id` must be forwarded downstream and returned as an HTTP response header. If absent, the Gateway generates an ID; do not inject this ID into the JSON body.
11. The Gateway must never trust client-supplied identity or role headers. Headers such as `X-User-Id` or `X-User-Role` from public networks must be stripped or overwritten exclusively from a trusted security context.
12. Configuration uses YAML and Spring Cloud Config Client. The Gateway does not read secrets directly from AWS Secrets Manager and does not receive separate secret injection.
13. Logging uses Logback + SLF4J, structured JSON, and MDC. Never log `Authorization` headers, access/refresh tokens, token-bearing cookies, sensitive request bodies, secrets, or raw RFID UIDs.
14. Java DTOs use standard classes rather than `record`s. Because the Gateway acts as a proxy pass-through, do not duplicate downstream domain response DTOs.
15. CORS, route target URIs, JWT verification material, origin allowlists, and timeouts must be configured via YAML/Spring Cloud Config; never hard-code environment-specific network addresses.
16. Do not automatically retry mutating requests without idempotency guarantees. For financial or physical operational calls, retries must never cause duplicate debits, provisioning, manual unlocks, or state mutations.
17. Do not modify public API paths to avoid route conflicts; deterministic route precedence must resolve overlaps in accordance with the API Schema.
18. This document does not cover CI/CD or deployment pipelines.

## Decision Status Legend

| Status | Meaning |
|---|---|
| `APPROVED` | Established in the General & Engineering PRD or explicitly approved by the project owner. |
| `PROPOSAL APPROVED` | Technical recommendation approved as an engineering standard. |
| `PENDING` | Not yet finalized. Implementations depending on it must not treat assumptions as final decisions. |
| `NOT APPLICABLE` | Not relevant to API Gateway; rationale must be stated. |
| `DROPPED / OUT OF SCOPE` | Must not be implemented in the prototype. |

---

# 1. Document Control and Version History

| Attribute | Value |
|---|---|
| Document Name | API Gateway PRD |
| Document ID | `CAZKA-PRD-GW-001` |
| Repository | `api-gateway` |
| Component | API Gateway |
| Version | `0.1` |
| Status | Draft for Review |
| Parent Document | General & Engineering PRD v1.1 |
| API Baseline | CAZKA API Schema |
| Auth Reference | Auth Service PRD v0.8 |
| Template Baseline | Individual Repository PRD Template v0.8 |
| Framework | Spring Cloud Gateway |
| Runtime Environment | `development` |
| Port | `PENDING` (initial candidate `8081`) |
| Application Name | `api-gateway` |
| Database | NOT APPLICABLE; Gateway has no database |
| Owner | CAZKA Project Team |
| Format | Markdown |

## 1.1 Version History

| Version | Date | Changes | Status |
|---|---|---|---|
| 0.1 | 22 Nov 2026 | Initial individual API Gateway PRD based on General & Engineering PRD v1.1, API Schema, and Auth Service PRD v0.8. | Draft for Review |
| 0.1-en | 30 Nov 2026 | Rewritten into standardized professional English while preserving all baseline requirements and contract tables. | Draft for Review |

# 2. References and Source Artifacts

| Artifact | Version/ID | Sections Referenced | Notes |
|---|---|---|---|
| General & Engineering PRD | v1.1 | Architecture, repository boundaries, technology baseline, API conventions, security, Request ID, timeouts/retries, logging, AWS observability, configuration. | Parent baseline. |
| API Schema | CAZKA API Schema | All public APIs: `API-AUTH`, `API-REG`, `API-CORE`, `API-BIL`, `API-CRD`, `API-SES`, `API-TEL`, `API-ANL`. | Source of truth for method, path, owner, and access. |
| Auth Service PRD | v0.8 | Auth API lifecycle, JWT configuration, access roles, issuer/audience/key distribution. | Token-validation contract dependency. |
| Auth ERD | CAZKA ERD v0.4 | No Gateway table ownership. | Gateway never accesses ERD tables. |
| Device Registry Service PRD | v0.1 | Public endpoint ownership for Device Registry. | Gateway proxies only. |
| Core Service PRD | v0.1 | `API-CORE-01..02`. | Gateway does not orchestrate manual unlock or service status. |
| Billing Service PRD | v0.1 | `API-BIL-01..03`. | Gateway does not manage tariffs. |
| Card Service PRD | v0.1 | `API-CRD-01..02`; top-up dropped. | Gateway does not manage balances or cards. |
| Session Service PRD | v0.1 | `API-SES-01..04`. | Gateway does not manage charging sessions. |
| Telemetry Service PRD | v0.1 | `API-TEL-01`; threshold APIs dropped. | Gateway does not process telemetry. |
| Analytics Service PRD | v0.1 | `API-ANL-01..04`. | Gateway does not compute aggregations. |
| Infrastructure PRD | v0.1 | Spring Cloud Config Server and secret resolution. | Gateway acts as Config Client. |
| Integration Test PRD | v0.1 | API contract, routing, security, failure, and end-to-end tests. | Parent test strategy. |

## 2.1 Position of API Gateway in Architecture

```text
cazka-dashboard
       |
       | HTTPS / JSON / Bearer access token
       v
+---------------------------+
|       API Gateway         |
|  Spring Cloud Gateway     |
|                           |
|  - CORS                   |
|  - Request ID             |
|  - Internal path blocking |
|  - Edge authentication    |
|  - Route selection        |
|  - Timeout/error mapping  |
|  - Access logging/metrics |
+---------------------------+
       |
       +----> auth-service
       +----> device-registry-service
       +----> core-service
       +----> billing-service
       +----> card-service
       +----> session-service
       +----> telemetry-service
       +----> analytics-service

Internal service-to-service APIs:
Core/domain service -> backend service directly over private service network
(Never exposed via public gateway routes)
```

# 3. Component Overview

API Gateway is the HTTP edge component for all public CAZKA dashboard APIs. The dashboard communicates with backend services exclusively through the Gateway rather than calling individual microservices directly.

The Gateway centralizes HTTP edge cross-cutting concerns, including:
- Public route matching and forwarding.
- Central CORS policy enforcement.
- `X-Request-Id` generation, validation, and propagation.
- Edge JWT authentication according to Auth Service trust configuration.
- Sanitization of client-supplied identity headers.
- Explicit blocking of internal `/internal/**` paths.
- Configurable timeouts and safe retry policies.
- Client-safe gateway error responses in the CAZKA envelope.
- Structured access/security logging, Micrometer metrics, and distributed tracing propagation.
- Rate limiting only if a mechanism and thresholds are formally approved.

The Gateway is not a business domain service and executes no domain business logic.

## 3.1 Objectives

1. Provide a single public HTTP base URL for `cazka-dashboard`.
2. Route every active public endpoint to its correct owning microservice.
3. Reject unauthenticated requests on protected routes before forwarding downstream.
4. Allow login and token refresh flows to operate without an access token.
5. Forward the bearer access token downstream so owning services can enforce fine-grained authorization.
6. Ensure domain services remain the authoritative enforcement point for role and resource authorization.
7. Generate or propagate `X-Request-Id`.
8. Echo the same `X-Request-Id` in the HTTP response header.
9. Enforce an explicit CORS allowlist for the dashboard.
10. Preserve downstream response bodies, headers, and status codes unchanged on pass-through.
11. Return gateway-generated errors using the standard CAZKA public error envelope without leaking internal details.
12. Isolate backend microservices and internal APIs from direct public access.

## 3.2 Non-Goals

- Login, password verification, refresh token issuance, token revocation, and logout business logic.
- User/role database or session persistence.
- Business-level role authorization and resource ownership enforcement.
- Station, locker, device, card, tariff, session, telemetry, or analytics CRUD.
- RFID tap event processing and Tap In / Tap Out orchestration.
- Wallet, balance, payment, or billing calculations.
- MQTT broker or IoT device communication.
- AWS IoT certificate provisioning.
- Database persistence or schema migrations.
- Service discovery platform implementation.
- Configuration or secret server responsibilities (owned by `infrastructure`).
- Static documentation or file hosting.
- Introducing new business endpoints.

# 4. Responsibilities, Scope, and Boundaries

## 4.1 In Scope

1. Route public `/api/v1/**` endpoints to owning services.
2. Enforce edge authentication on protected public endpoints.
3. Exempt Auth login and refresh endpoints from access-token requirements.
4. Forward `Authorization` bearer tokens downstream.
5. Strip untrusted client-supplied identity headers before forwarding.
6. Generate, validate, and propagate `X-Request-Id`.
7. Handle CORS preflight and actual browser requests.
8. Configure route target URIs externally.
9. Configure downstream connect and read timeouts externally.
10. Relay downstream errors unchanged and wrap gateway failures in the CAZKA error envelope.
11. Standard observability: structured JSON Logback logs, MDC, Micrometer OTLP metrics, and OpenTelemetry tracing.
12. Public routing protection blocking `/internal/v1/**` (and all `/internal/**`).
13. Preserve file-download responses such as CSV export (`API-SES-02`).
14. Deterministic route ordering for overlapping path prefixes.

## 4.2 Out of Scope

| Area | Owner | Gateway Boundary |
|---|---|---|
| User accounts, passwords, token issuance/refresh/revocation | Auth Service | Gateway only verifies access JWTs at the edge. |
| Role/resource authorization | Owning domain service | Gateway is not the sole authorization enforcement point. |
| Station/locker/device CRUD | Device Registry | Route and forward only. |
| Manual unlock & locker service status | Core Service | Gateway never sends MQTT commands directly. |
| Tariff management & cost calculation | Billing Service | Gateway never modifies or calculates tariffs. |
| RFID card status, balance & payments | Card Service | Gateway never inspects balances or processes payments. |
| Session lifecycle & tap events | Session Service / Core | Gateway never alters session states. |
| Electrical telemetry & power curves | Telemetry Service | Gateway never persists time-series data. |
| Revenue, energy & utilization analytics | Analytics Service | Gateway never computes aggregates. |
| Internal backend APIs | Private service network | Never published on public gateway routes. |
| MQTT traffic | AWS IoT Core | Not HTTP Gateway traffic. |
| Central YAML & secrets | Spring Cloud Config Server (`infrastructure`) | Gateway is a Config Client only. |

## 4.3 Data Ownership

| Resource | Ownership |
|---|---|
| PostgreSQL tables | NOT APPLICABLE |
| User/token persistence | Auth Service |
| Business data | Owning domain microservices |
| Gateway runtime configuration | Spring Cloud Config Server |
| Access logs, metrics & traces | Observability platform; not business tables |
| Request correlation ID | Generated/propagated per HTTP request; never persisted as a business record |

The Gateway must never open a JDBC connection to the `cazka` database and holds zero read or write privileges on any business table.

## 4.4 Consumers and Providers

| Consumer / Provider | Direction | Capability |
|---|---|---|
| `cazka-dashboard` | Dashboard → Gateway | Consumes all public backend APIs through one base URL. |
| Auth Service | Gateway ↔ Auth | Login/refresh/logout/me routes and RS256 public key validation contract. |
| Domain microservices | Gateway → Services | Receive routed public API requests. |
| Spring Cloud Config Server | Config Server → Gateway | Delivers YAML configuration, route targets, and resolved public verification keys. |
| CloudWatch Agent / OTLP Collector | Gateway → Collector | Collects structured logs, Micrometer metrics, and OpenTelemetry traces. |
| ESP32 / AWS IoT Core | Bypasses Gateway | Uses MQTT directly over the IoT path. |

# 5. Public Route Map

All routes below originate from the CAZKA API Schema. The Gateway performs explicit HTTP method and path matching and forwards requests to the owning service without rewriting public methods or paths.

## 5.1 Route Table

| Domain / Service | Public API | Method and Path | Target Service | Edge Authentication |
|---|---|---|---|---|
| Auth | `API-AUTH-01` | `POST /api/v1/auth/login` | `auth-service` | Public (unauthenticated) |
| Auth | `API-AUTH-02` | `POST /api/v1/auth/refresh` | `auth-service` | Public (refresh-token flow) |
| Auth | `API-AUTH-03` | `POST /api/v1/auth/logout` | `auth-service` | Protected |
| Auth | `API-AUTH-04` | `GET /api/v1/auth/me` | `auth-service` | Protected |
| Registry | `API-REG-01` | `GET /api/v1/stations` | `device-registry-service` | Protected |
| Registry | `API-REG-02` | `POST /api/v1/stations` | `device-registry-service` | Protected |
| Registry | `API-REG-03` | `PATCH /api/v1/stations/{stationId}` | `device-registry-service` | Protected |
| Registry | `API-REG-04` | `GET /api/v1/stations/{stationId}/lockers` | `device-registry-service` | Protected |
| Registry | `API-REG-05` | `POST /api/v1/stations/{stationId}/lockers` | `device-registry-service` | Protected |
| Registry | `API-REG-06` | `POST /api/v1/lockers/{lockerId}/replace-device` | `device-registry-service` | Protected |
| Registry | `API-REG-07` | `POST /api/v1/devices/{deviceId}/revoke` | `device-registry-service` | Protected |
| Registry | `API-REG-08` | `PATCH /api/v1/lockers/{lockerId}` | `device-registry-service` | Protected |
| Registry | `API-REG-09` | `GET /api/v1/registry/audit-logs` (and `/api/v1/device-registry/audit-logs` alias) | `device-registry-service` | Protected |
| Core | `API-CORE-01` | `POST /api/v1/lockers/{lockerId}/manual-unlock` | `core-service` | Protected |
| Core | `API-CORE-02` | `PATCH /api/v1/lockers/{lockerId}/service-status` | `core-service` | Protected |
| Billing | `API-BIL-01` | `GET /api/v1/tariffs/active` | `billing-service` | Protected |
| Billing | `API-BIL-02` | `GET /api/v1/tariffs/history` | `billing-service` | Protected |
| Billing | `API-BIL-03` | `POST /api/v1/tariffs` | `billing-service` | Protected |
| Card | `API-CRD-01` | `GET /api/v1/cards` | `card-service` | Protected |
| Card | `API-CRD-02` | `POST /api/v1/cards` | `card-service` | Protected |
| Session | `API-SES-01` | `GET /api/v1/sessions` | `session-service` | Protected |
| Session | `API-SES-02` | `GET /api/v1/sessions/export-csv` | `session-service` | Protected |
| Session | `API-SES-03` | `GET /api/v1/sessions/{sessionId}` | `session-service` | Protected |
| Session | `API-SES-04` | `GET /api/v1/stations/{stationId}/realtime-states` | `session-service` | Protected |
| Telemetry | `API-TEL-01` | `GET /api/v1/telemetry/sessions/{sessionId}/power-curve` | `telemetry-service` | Protected |
| Analytics | `API-ANL-01` | `GET /api/v1/analytics/realtime-overview` | `analytics-service` | Protected |
| Analytics | `API-ANL-02` | `GET /api/v1/analytics/period-summary` | `analytics-service` | Protected |
| Analytics | `API-ANL-03` | `GET /api/v1/analytics/trends` | `analytics-service` | Protected |
| Analytics | `API-ANL-04` | `GET /api/v1/analytics/utilization` | `analytics-service` | Protected |

`API-CRD-03` top-up, `API-TEL-02/03` threshold APIs, and other dropped endpoints must never have active routes.

## 5.2 Logical Route Groupings

The groupings below organize route configuration without changing public endpoint paths:

| Route Grouping | Path Predicate | Target |
|---|---|---|
| `auth-routes` | `/api/v1/auth/**` | `auth-service` |
| `core-locker-routes` | `/api/v1/lockers/*/manual-unlock` and `/api/v1/lockers/*/service-status` | `core-service` |
| `session-realtime-states-route` | `/api/v1/stations/*/realtime-states` | `session-service` |
| `registry-routes` | Station, locker, device, and registry audit endpoints (excluding Core & Session overrides) | `device-registry-service` |
| `billing-routes` | `/api/v1/tariffs/**` | `billing-service` |
| `card-routes` | `/api/v1/cards/**` (excluding dropped `/topup`) | `card-service` |
| `session-routes` | `/api/v1/sessions/**` (`export-csv` before `{sessionId}`) | `session-service` |
| `telemetry-routes` | `/api/v1/telemetry/sessions/*/power-curve` | `telemetry-service` |
| `analytics-routes` | `/api/v1/analytics/**` | `analytics-service` |

## 5.3 Mandatory Route Precedence

Overlapping path prefixes must be resolved explicitly:

### Conflict A: Locker Registry vs. Core

- Registry: `PATCH /api/v1/lockers/{lockerId}`, `POST /api/v1/lockers/{lockerId}/replace-device`, `GET /api/v1/lockers/{lockerId}/devices-history`.
- Core: `POST /api/v1/lockers/{lockerId}/manual-unlock`.
- Core: `PATCH /api/v1/lockers/{lockerId}/service-status`.

Specific Core matchers for `API-CORE-01` and `API-CORE-02` must precede Device Registry locker routes. Never bind a single catch-all `/api/v1/lockers/**` route to one service.

### Conflict B: Station Registry vs. Session Realtime States

- Registry: `GET /api/v1/stations/{stationId}/lockers`.
- Session: `GET /api/v1/stations/{stationId}/realtime-states`.

The specific `/realtime-states` matcher for `session-service` must precede generic station routes targeting `device-registry-service`.

### Route Matching Rules

1. Use explicit HTTP method + path pattern matching on all allowlisted routes.
2. More specific paths must always have higher precedence than broader paths.
3. Generic routes must never shadow routes owned by another service.
4. Restrict routes by HTTP method as well as path to prevent ambiguity.
5. Automated route and startup tests must fail if an overlapping predicate is misordered or an internal route is registered.
6. Requests to unregistered public paths must return `404 ERR_NOT_FOUND`; never forward unmatched paths to a fallback service.

# 6. Authentication and Authorization Boundary

## 6.1 Edge Authentication

The Gateway validates bearer access JWTs on all protected routes before forwarding downstream.

Public auth routes (no access token required):
- `POST /api/v1/auth/login`
- `POST /api/v1/auth/refresh`

Protected auth routes (valid access JWT required):
- `POST /api/v1/auth/logout`
- `GET /api/v1/auth/me`

All non-auth public routes in the route table require a valid bearer access token.

Validation rules:
- Tokens must carry a valid signature verified against trusted public key material.
- Expired tokens must be rejected (`401 ERR_TOKEN_EXPIRED`).
- Tokens with invalid format, unsupported algorithm, wrong issuer, or invalid required claims must be rejected (`401 ERR_UNAUTHORIZED`).
- Unsigned JWTs or disabled signature verification are strictly prohibited.
- Algorithm (`RS256`), issuer, claims, and key distribution must match `auth-service`.
- Never hard-code HMAC secrets or RSA private keys in the Gateway.

## 6.2 Token Validation Contract

| Aspect | Status | Gateway Requirement |
|---|---|---|
| Access token TTL | 900 seconds / 15 minutes (`PROPOSAL APPROVED`) | Respect the `exp` claim; never extend token lifetime. |
| Refresh token TTL | 7 days (`PROPOSAL APPROVED`) | Refresh tokens are never accepted as bearer access tokens for business routes. |
| JWT signing algorithm | `RS256` | Accept only `RS256` explicitly. |
| Verification key | RSA public key via Config Server (`jwt` profile) | Load public key exclusively from trusted configuration. |
| Issuer | `cazka-auth-service` (configurable) | Validate `iss` claim against configured issuer. |
| Required claims | `sub` (UUID), `username`, `role` (`OWNER`/`OPERATOR`) | Reject tokens missing required claims. |

**Note:** API Gateway is never a token issuer. Tokens are issued, rotated, and revoked exclusively by `auth-service`.

## 6.3 Authorization Boundary

The Gateway acts as an edge authentication gate, while fine-grained role and resource authorization remains enforced by the owning domain service.

Examples:
- `API-REG-02` (OWNER only): `device-registry-service` rejects `OPERATOR`.
- `API-BIL-03` (OWNER only): `billing-service` enforces role checks.
- `API-REG-09` (OWNER only): `device-registry-service` enforces role checks.
- `API-CRD-02`, `API-CORE-01/02` (OWNER & OPERATOR): owning services enforce access.

Rules:
1. The Gateway does not replace downstream role enforcement.
2. The Gateway does not infer resource ownership solely from URLs.
3. The Gateway forwards the `Authorization` bearer token downstream.
4. Downstream services independently enforce authorization.
5. Avoid maintaining duplicate, diverging role policy matrices between the Gateway and domain services.

## 6.4 Identity Header Trust

Clients must never assert their identity via forged headers such as:
- `X-User-Id`
- `X-Username`
- `X-User-Role`
- `X-Authenticated-User`
- `X-Authenticated-User-Id`
- `X-Authenticated-User-Role`

The Gateway must strip all of these headers from incoming public requests prior to forwarding and never log bearer tokens.

# 7. Request ID and Distributed Tracing

## 7.1 `X-Request-Id`

1. Read incoming `X-Request-Id` header.
2. If absent, blank, oversized (>128 chars), or containing unsafe characters, generate a new UUID.
3. Attach the resolved ID to Logback MDC (`requestId`).
4. Propagate the exact same `X-Request-Id` header downstream.
5. Echo the exact same `X-Request-Id` in the HTTP response header (including gateway-generated error responses) without modifying JSON payloads.

## 7.2 W3C Trace Context

- Propagate W3C `traceparent`/`tracestate` headers via Micrometer Tracing + OpenTelemetry.
- `X-Request-Id` and `traceId` serve distinct purposes and do not replace one another.
- Never use `traceId` as a business idempotency key.
- Capture server spans for incoming HTTP requests and client spans for downstream forwarding.

# 8. CORS and HTTP Edge Policy

## 8.1 CORS

The Gateway enforces central browser CORS policy:
- Allow only explicitly configured dashboard origins (`cazka.gateway.cors.allowed-origins`).
- Never pair wildcard origins (`*`) with `allowCredentials=true`.
- Permit active HTTP methods (`GET`, `POST`, `PATCH`, `OPTIONS`).
- Allow required headers (`Authorization`, `Content-Type`, `X-Request-Id`, `Accept`).
- Expose `X-Request-Id` and `Content-Disposition` (needed for CSV downloads).
- Permit `OPTIONS` preflight requests without a bearer token.

## 8.2 HTTP Header Handling

- Preserve `Authorization`, `Content-Type`, `Accept`, `X-Request-Id`, and W3C trace context on forwarding.
- Strip hop-by-hop headers via Spring Cloud Gateway built-in filters.
- Honor `X-Forwarded-For` for access logs only when `cazka.gateway.trust-forwarded-headers=true`.
- Never leak internal service hostnames or URIs in error responses.
- Preserve `Content-Disposition` and `Content-Type` on binary/CSV responses.

## 8.3 CSV Streaming (`API-SES-02`)

- Relay `Content-Type: text/csv` and `Content-Disposition` headers unchanged.
- Never parse CSV payloads as JSON.
- Relay downstream errors as error responses rather than corrupted download files.

# 9. Downstream Routing and Target Configuration

## 9.1 Target URIs

Downstream URIs are never hard-coded and are supplied via Spring Cloud Config Server (`api-gateway.yml`):
- `CAZKA_AUTH_SERVICE_URI`
- `CAZKA_REGISTRY_SERVICE_URI`
- `CAZKA_CORE_SERVICE_URI`
- `CAZKA_BILLING_SERVICE_URI`
- `CAZKA_CARD_SERVICE_URI`
- `CAZKA_SESSION_SERVICE_URI`
- `CAZKA_TELEMETRY_SERVICE_URI`
- `CAZKA_ANALYTICS_SERVICE_URI`

## 9.2 Route URI Requirements

- Downstream services must reside inside the private backend network trust boundary.
- The Gateway must never expose internal management ports or `/internal/**` endpoints publicly.
- Public paths, query parameters, and request bodies are forwarded without semantic mutation.
- Route IDs must remain stable and low-cardinality for logs, metrics, and traces.

# 10. Timeout, Retry, and Resilience

## 10.1 Timeouts

Connect and read timeouts are externally configurable via `cazka.gateway.http.connect-timeout-ms` and `cazka.gateway.http.read-timeout-ms` and wired directly into the Gateway's `ClientHttpRequestFactory`.

## 10.2 Retry Policy

| Request Type | Retry Policy |
|---|---|
| Read-only `GET` | May only retry transient network failures if explicitly approved and bounded (max 3 attempts with backoff). |
| Mutating `POST` / `PATCH` (create, charge, manual unlock, status change) | Never blind-retry without end-to-end idempotency guarantees. |
| Auth login / refresh / logout | Never auto-retry. |

The Gateway must never alter, fabricate, or strip `idempotencyKey` fields in request bodies.

## 10.3 Circuit Breaker & Rate Limits

- Circuit breakers and edge rate limiting remain out of baseline scope unless backed by approved storage and thresholds (Redis is not part of the approved stack).
- Never return fabricated success responses when downstream services fail.

# 11. Response and Error Handling

## 11.1 Downstream Response Pass-Through

When a downstream microservice responds, the Gateway preserves HTTP status, response envelope, `code`, `message`, `data`/`errors`, timestamps, and headers, while ensuring `X-Request-Id` is echoed.

## 11.2 Gateway-Generated Errors

Errors generated at the Gateway edge always follow the standard CAZKA public error envelope:

```json
{
  "success": false,
  "code": "ERR_BAD_GATEWAY",
  "message": "Downstream service is temporarily unreachable",
  "timestamp": "2026-11-30T04:00:00Z"
}
```

## 11.3 Error Mapping Principles

| Condition | HTTP Status | Error Code | Rule |
|---|---:|---|---|
| Missing/invalid access token on protected route | `401` | `ERR_UNAUTHORIZED` | Gateway error envelope; never leak token/key internals. |
| Expired access token | `401` | `ERR_TOKEN_EXPIRED` | Gateway error envelope. |
| Valid auth, role rejected downstream | `403` | Provider code | Pass through unchanged. |
| Unknown path, dropped endpoint, or `/internal/**` | `404` | `ERR_NOT_FOUND` | Gateway error envelope; never forward `/internal/**`. |
| Downstream unreachable / connection refused | `502` | `ERR_BAD_GATEWAY` | Safe gateway envelope; no internal hostnames. |
| Downstream timeout | `504` | `ERR_GATEWAY_TIMEOUT` | Safe gateway envelope; no fabricated success. |
| Downstream 4xx/5xx domain error | Provider status | Provider code | Pass through unchanged. |
| Unexpected gateway exception | `500` | `ERR_INTERNAL_SERVER` | Safe gateway envelope; correlation ID in header. |

Gateway error bodies must never include stack traces, internal hostnames/IPs, SQL errors, credentials, tokens, or secret values.

# 12. Functional Requirements

| Requirement ID | Requirement | Priority | Acceptance Criteria |
|---|---|---|---|
| FR-GW-01 | Single public entry point | MUST | Dashboard accesses all public backend APIs through the Gateway. |
| FR-GW-02 | Route public APIs | MUST | All active `API-AUTH/REG/CORE/BIL/CRD/SES/TEL/ANL` endpoints reach their owning service. |
| FR-GW-03 | Route precedence | MUST | Overlapping `/lockers/**` and `/stations/**/realtime-states` resolve to the right service. |
| FR-GW-04 | Edge authentication | MUST | Protected routes reject missing, invalid, and expired access tokens. |
| FR-GW-05 | Public auth routes | MUST | Login and refresh succeed without an access token; refresh tokens are verified by Auth Service. |
| FR-GW-06 | Auth propagation | MUST | Bearer access tokens are forwarded downstream. |
| FR-GW-07 | Authorization boundary | MUST | Owning domain services enforce role and resource authorization. |
| FR-GW-08 | Request ID | MUST | Propagate valid or generated `X-Request-Id` downstream and in response headers. |
| FR-GW-09 | Trace propagation | MUST | Propagate W3C trace context and instrument OpenTelemetry spans. |
| FR-GW-10 | CORS | MUST | Only approved dashboard origins, methods, and headers are allowed. |
| FR-GW-11 | Internal API isolation | MUST | `/internal/**` (including `/internal/v1/**`) is strictly blocked with `404 ERR_NOT_FOUND`. |
| FR-GW-12 | MQTT separation | MUST | Gateway never accepts or routes AWS IoT MQTT topics. |
| FR-GW-13 | Response pass-through | MUST | Downstream status, headers, and error codes are preserved unchanged. |
| FR-GW-14 | Gateway error envelope | MUST | Edge failures use `ApiErrorResponse` without leaking internal details. |
| FR-GW-15 | Config-driven route URIs | MUST | Target URIs come from YAML/Spring Cloud Config. |
| FR-GW-16 | Timeout handling | MUST | Connect/read timeouts are externally configurable and enforced. |
| FR-GW-17 | Safe retry | MUST | No blind retries on mutating or side-effecting requests. |
| FR-GW-18 | CSV streaming | MUST | `API-SES-02` preserves `Content-Type` and `Content-Disposition` headers and body. |
| FR-GW-19 | Header sanitization | MUST | Untrusted client identity headers are stripped prior to forwarding. |
| FR-GW-20 | No business persistence | MUST | Zero PostgreSQL/JPA connections or migrations. |
| FR-GW-21 | Observability | MUST | Structured JSON logs, MDC, Micrometer OTLP metrics, and OpenTelemetry tracing with sensitive-data exclusion. |
| FR-GW-22 | Route contract validation | MUST | Automated tests detect missing, misordered, or internal route leaks. |

# 13. Architecture and Dependencies

## 13.1 Request Processing Pipeline

```text
HTTP Request
    |
    v
Micrometer Observation / OpenTelemetry Tracing Filter
    |
    v
GatewayRequestLoggingFilter (X-Request-Id, MDC, Access Log, Micrometer Timer)
    |
    v
InternalPathBlockingFilter (Explicit /internal/** -> 404 ERR_NOT_FOUND)
    |
    v
Spring Security Filter Chain (CORS + EdgeJwtAuthenticationFilter)
    |
    v
Spring Cloud Gateway RouterFunction (PublicRouteCatalog Precedence + Header Stripping)
    |
    v
Downstream Microservice (Configured Connect/Read Timeouts)
    |
    v
Response Pass-Through / GatewayExceptionHandler + X-Request-Id Response Header
    |
    v
HTTP Response
```

## 13.2 Dependencies

| Dependency | Purpose | Status |
|---|---|---|
| Java 25 | Runtime & Virtual Threads | APPROVED |
| Spring Boot 4.1.1 | Application framework | APPROVED |
| Spring Cloud Gateway Server WebMVC (`2025.1.5`) | HTTP edge routing & proxying | APPROVED |
| Spring Security & Nimbus JOSE + JWT | Stateless RS256 edge JWT verification | APPROVED |
| Spring Cloud Config Client | Centralized YAML & resolved configuration | APPROVED |
| Project Lombok | Boilerplate reduction (`@Getter`, `@Setter`, constructors, `@Slf4j`) | APPROVED |
| Logback + Logstash Encoder (`8.1`) | Structured UTC+7 JSON logs & MDC allowlist | APPROVED |
| Micrometer OTLP + OpenTelemetry Bridge | Metrics & distributed trace OTLP export | APPROVED |
| PostgreSQL / JPA / Redis | Not applicable / not approved | EXCLUDED |

# 14. Engineering Implementation Conventions

## 14.1 Package Structure

```text
api-gateway/
├── Dockerfile
├── README.md
├── pom.xml
├── mvnw
├── mvnw.cmd
└── src/
    ├── main/
    │   ├── java/com/cazka/gateway/
    │   │   ├── ApiGatewayApplication.java
    │   │   ├── common/
    │   │   │   ├── error/GatewayExceptionHandler.java
    │   │   │   ├── headers/GatewayHeaders.java
    │   │   │   └── response/ApiErrorResponse.java
    │   │   ├── config/
    │   │   │   ├── GatewayProperties.java
    │   │   │   ├── GatewayRouteConfiguration.java
    │   │   │   └── SecurityConfiguration.java
    │   │   ├── observability/
    │   │   │   ├── GatewayMetrics.java
    │   │   │   └── GatewayRequestLoggingFilter.java
    │   │   ├── routing/
    │   │   │   └── PublicRouteCatalog.java
    │   │   └── security/
    │   │       ├── EdgeJwtAuthenticationFilter.java
    │   │       ├── InternalPathBlockingFilter.java
    │   │       ├── JwtPrincipal.java
    │   │       └── RsaJwtVerifier.java
    │   └── resources/
    │       ├── application.yml
    │       └── logback-spring.xml
    └── test/
        ├── java/com/cazka/gateway/
        │   ├── ApiGatewayApplicationTests.java
        │   ├── ApiGatewayIntegrationTest.java
        │   ├── TestJwtSupport.java
        │   ├── observability/GatewayRequestLoggingFilterTest.java
        │   └── routing/PublicRouteCatalogTest.java
        └── resources/application.yml
```

## 14.2 DTO, Serialization, and Dependency Rules

- Gateway-generated error envelopes use standard Java classes (not `record`s) with Lombok getters.
- Downstream request and response payloads are proxied without duplicating domain DTOs.
- Gateway must never import JPA entities, repositories, or domain modules from other microservices.
- Code formatting is enforced with Spotless (`google-java-format`, AOSP style).

# 15. Configuration and Spring Cloud Config

- Official runtime environment: `development` (`local` is a developer execution mode, not a separate environment).
- Gateway imports `jwt` and `observability` shared profiles plus `api-gateway.yml` from `infrastructure` Spring Cloud Config Server.
- Gateway never accesses AWS Secrets Manager directly and never receives Auth Service's RSA private signing key.

# 16. Error Handling & Status Responses

- Downstream domain error codes (`ERR_INVALID_CREDENTIALS`, `ERR_VALIDATION_FAILED`, `ERR_INSUFFICIENT_BALANCE`, `ERR_SESSION_CONFLICT`, etc.) are relayed unchanged.
- Edge errors are mapped cleanly by `SecurityConfiguration`, `EdgeJwtAuthenticationFilter`, `InternalPathBlockingFilter`, and `GatewayExceptionHandler`.

# 17. Security and Privacy

1. Public backend APIs are accessible exclusively through API Gateway.
2. Protected routes validate RS256 JWT signature, issuer, expiration, and required claims.
3. Only `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `OPTIONS /**`, `/actuator/health/**`, and `/actuator/info` are unauthenticated.
4. `/internal/**` is blocked unconditionally at the gateway edge (`404 ERR_NOT_FOUND`).
5. Client-supplied identity headers are stripped before forwarding.
6. Tokens, cookies, and secrets are never logged or exposed in traces or error responses.
7. Sensitive `/actuator/**` endpoints (such as `/actuator/metrics`) require authentication.
8. Backend services remain isolated inside private network boundaries and continue enforcing domain authorization.

# 18. Logging, Metrics, Tracing, and Observability

Aligned with the CAZKA `auth-service` and `infrastructure` observability standard:

- **Dual-mode `logback-spring.xml`:** Controlled by `CAZKA_LOG_JSON_ENABLED` (`true` = UTC+7 `Asia/Jakarta` JSON via `LogstashEncoder` with allowlisted MDC keys; `false` = plain Spring Boot console).
- **Allowlisted MDC Fields:** `requestId`, `traceId`, `spanId`, `operation`, `routeId`, `downstreamService`, `clientApp`, `clientIp`, `httpMethod`, `httpPath`, `httpStatus`, `durationMs`, `outcome`, `errorCode`, `userId`, `deviceId`, `stationId`, `lockerId`, `sessionId`.
- **Custom Low-Cardinality Micrometer Meters (`GatewayMetrics`):**
  - `cazka.gateway.requests` (Timer: `route_id`, `downstream_service`, `method`, `status`, `outcome`)
  - `cazka.gateway.auth.rejected` (Counter: `error_code`)
  - `cazka.gateway.internal.blocked` (Counter: `method`)
  - `cazka.gateway.downstream.errors` (Counter: `route_id`, `downstream_service`, `error_code`)
- **OTLP Export:** Metrics and W3C OpenTelemetry traces exported via OTLP (`management.otlp.*`) to Amazon CloudWatch Agent / AWS X-Ray when enabled in the `observability` profile.

# 19. Non-Functional Requirements

| ID | Category | Requirement | Validation |
|---|---|---|---|
| GW-NFR-01 | Availability | Single public entry point with safe downstream failure envelopes. | Integration tests |
| GW-NFR-02 | Security | Protected routes enforce valid RS256 access JWTs. | Security test matrix |
| GW-NFR-03 | Authorization | Owning microservices remain authoritative for role/resource access. | Cross-role contract tests |
| GW-NFR-04 | Traceability | `X-Request-Id` and W3C trace context propagate downstream. | Filter & integration tests |
| GW-NFR-05 | Routing correctness | Every active public route reaches its owning service. | Route catalog & integration tests |
| GW-NFR-06 | Route isolation | `/internal/**` and dropped endpoints are never exposed. | Negative route tests |
| GW-NFR-07 | Response integrity | Downstream bodies, status codes, and headers remain intact. | Proxy & CSV tests |
| GW-NFR-08 | Resilience | Configurable timeouts; no unsafe retries on mutating calls. | Timeout/unreachable tests |
| GW-NFR-09 | Privacy | Logs and traces omit tokens, secrets, and sensitive payloads. | Log inspection |
| GW-NFR-10 | Performance | Virtual threads enabled; overhead tracked via Micrometer timers. | Metrics & load testing |
| GW-NFR-11 | Maintainability | Explicit route catalog, Lombok boilerplate reduction, Spotless formatting. | Code review & build verify |

# 20. Testing Strategy and Test Matrix

- **Unit Tests:** `PublicRouteCatalogTest` (precedence, public-only invariant, low-cardinality matching) and `GatewayRequestLoggingFilterTest` (`X-Request-Id` sanitization, MDC lifecycle, Actuator exclusion, Micrometer timer recording).
- **Integration Tests (`ApiGatewayIntegrationTest`):** Embedded HTTP downstream stubs verifying:
  - `GW-SEC-01..12`: Missing/malformed/expired JWT rejection, public login/refresh, forged identity header stripping, unauthenticated & authenticated `/internal/**` blocking, dropped endpoint `404`, CORS preflight, and Actuator security.
  - `GW-FAIL-01..12`: Downstream unreachable (`502 ERR_BAD_GATEWAY`), downstream timeout (`504 ERR_GATEWAY_TIMEOUT`), Conflict A & B precedence, CSV export header preservation, and `X-Request-Id` propagation.

# 21. Acceptance Criteria and Definition of Done

1. All active public APIs from the API Schema are explicitly allowlisted and routed to their owning services.
2. Login and refresh are accessible without an access token; protected routes enforce RS256 JWT verification.
3. Overlapping Locker/Core and Station/Session routes resolve deterministically by precedence.
4. `/internal/**` (including `/internal/v1/**`) and dropped endpoints are blocked with `404 ERR_NOT_FOUND`.
5. `X-Request-Id` and W3C trace context propagate cleanly; response headers echo `X-Request-Id`.
6. CORS permits only configured origins, methods, and headers.
7. Downstream responses, CSV downloads, and domain errors pass through unchanged.
8. Connect/read timeouts are externalized and enforced without unsafe mutating retries.
9. Gateway remains stateless with zero database dependencies.
10. Structured UTC+7 JSON logs, MDC, Micrometer OTLP metrics, and OpenTelemetry tracing align with `auth-service` and `infrastructure`.
11. Spotless formatting and full automated Maven verification (`clean verify`) pass.

# 22. Risks, Assumptions, and Constraints

| ID | Risk / Assumption | Impact | Mitigation | Status |
|---|---|---|---|---|
| GW-R01 | Downstream JWT/identity trust alignment across services. | Inconsistent downstream auth enforcement. | Standardize downstream token/identity trust model across services. | TRACKED |
| GW-R02 | Overlapping `/api/v1/lockers/**` and `/api/v1/stations/**` prefixes. | Misrouted operational requests. | Explicit ordered `PublicRouteCatalog` + automated precedence tests. | CONTROLLED |
| GW-R03 | Blind retries on mutating requests. | Duplicate unlock, provisioning, or billing side effects. | No automatic retry on mutating endpoints. | CONTROLLED |
| GW-R04 | Forged client identity headers (`X-User-*`, `X-Authenticated-User-*`). | Privilege escalation. | Strip all untrusted identity headers on every route. | CONTROLLED |
| GW-R05 | Public exposure of `/internal/**` endpoints. | Unauthorized access to internal service-to-service APIs. | Dual defense: `PublicRouteCatalog` startup invariant + `InternalPathBlockingFilter` (`404`). | CONTROLLED |

# 23. Pending Decisions

| ID | Decision Needed | Impact |
|---|---|---|
| GW-P01 | Production/staging TLS & custom domain topology | Final public dashboard base URL |
| GW-P02 | Downstream identity propagation standard (JWT validation vs. gateway-signed identity headers) | Cross-service authorization uniformity |
| GW-P03 | Rate limiting storage and per-route thresholds | Edge abuse protection |
| GW-P04 | Log retention, trace sampling percentage, and SLO alert thresholds | Operational monitoring |

# 24. Glossary

| Term | Definition |
|---|---|
| API Gateway | Single public HTTP entry point for `cazka-dashboard` APIs. |
| Route | Explicit HTTP method + path predicate mapping a public request to its owning microservice. |
| Edge Authentication | Verifying RS256 bearer access JWTs at the Gateway before forwarding downstream. |
| Authorization | Deciding whether an authenticated actor may perform an action on a resource (owned by domain services). |
| Request ID | Correlation identifier propagated via `X-Request-Id`. |
| Trace ID | Distributed tracing identifier propagated via W3C Trace Context, distinct from Request ID. |
| Pass-Through | Forwarding downstream responses without altering contract semantics. |

---

**End of Document — CAZKA API Gateway PRD v0.1**
