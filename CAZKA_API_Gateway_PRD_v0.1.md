---
document_id: CAZKA-PRD-GW-001
title: CAZKA API Gateway Product Requirements Document
version: "0.1"
status: draft_for_review
language: id-ID
last_updated: 2026-11-22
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

> Dokumen ini menetapkan kebutuhan, route map, edge security, request/trace propagation, CORS, timeout, resilience, error handling, dan implementasi untuk repository `api-gateway`. API Gateway menjadi satu-satunya entry point HTTP public dashboard ke backend CAZKA. Dokumen ini merupakan turunan General & Engineering PRD v1.1 dan harus dibaca bersama API Schema, Auth Service PRD, serta PRD service provider.

## Instruksi untuk Kontributor dan AI

1. General & Engineering PRD v1.1 adalah baseline utama CAZKA. PRD ini tidak boleh mengubah product scope, business rules, atau API contract yang telah disetujui.
2. API Gateway menggunakan Spring Cloud Gateway pada Java 25, Spring Boot 4.1.1, Maven, dan group ID `com.cazka`.
3. Semua public HTTP API dashboard hanya diekspos melalui API Gateway. Backend services tidak boleh diekspos langsung ke jaringan publik.
4. API Gateway melakukan edge authentication/token validation sesuai trust configuration yang disepakati. Authorization berdasarkan role, kepemilikan resource, dan business rules tetap ditegakkan oleh service pemilik endpoint.
5. API Gateway tidak memiliki tabel bisnis, tidak mengakses database CAZKA, dan tidak memiliki database migration.
6. Hanya public routes `/api/v1/**` yang boleh dipublikasikan. Internal API `/internal/v1/**` tidak boleh diekspos melalui gateway public.
7. AWS IoT MQTT traffic tidak melewati HTTP API Gateway. MQTT tetap melalui AWS IoT Core dan backend IoT path yang ditentukan.
8. Pertahankan method, path, API ID, response envelope, error code downstream, dan `idempotencyKey` sesuai API Schema. Jangan membuat API bisnis baru di Gateway.
9. `API-TEL-02`, `API-TEL-03`, `API-CRD-03`, dan `INT-SES-04` yang sudah DROPPED tidak boleh dipublikasikan/routed sebagai fitur aktif.
10. `X-Request-Id` harus diteruskan ke downstream dan dikembalikan sebagai response header. Jika tidak ada, Gateway harus membuat ID; jangan menambahkan ID ini ke JSON body.
11. Gateway tidak boleh mempercayai identity/role headers yang dikirim client. Header seperti `X-User-Id` atau `X-User-Role` dari internet harus dihapus atau ditimpa oleh nilai yang hanya berasal dari trusted security context.
12. Konfigurasi menggunakan YAML dan Spring Cloud Config Client. Gateway tidak mengambil secret langsung dari AWS Secrets Manager dan tidak menerima secret injection terpisah.
13. Logging menggunakan Logback + SLF4J, structured JSON, dan MDC. Jangan log Authorization header, access/refresh token, cookie berisi token, request body sensitif, secret, atau raw RFID UID.
14. DTO Java menggunakan class biasa, bukan `record`. Jika Gateway tidak memiliki domain DTO karena hanya melakukan proxy pass-through, jangan membuat DTO duplikat untuk response tiap service.
15. CORS, route target URI, JWT verification material, origin allowlist, dan timeout harus dikonfigurasi melalui YAML/Cloud Config; jangan hard-code environment-specific addresses.
16. Jangan melakukan retry otomatis pada mutating request tanpa idempotency guarantee. Khusus request finansial/operasional, retry tidak boleh menyebabkan debit, provisioning, manual unlock, atau perubahan status ganda.
17. Jangan mengubah public API path untuk menghindari route conflict; route precedence harus menyelesaikan overlap sesuai API Schema.
18. Dokumen ini tidak mencakup CI/CD atau deployment.

## Status Keputusan

| Status | Makna |
|---|---|
| `DISETUJUI` | Telah ditetapkan pada General & Engineering PRD atau persetujuan eksplisit pemilik proyek. |
| `PROPOSAL DISETUJUI` | Rekomendasi teknis telah disetujui sebagai engineering standard. |
| `PENDING` | Belum diputuskan. Implementasi yang bergantung padanya tidak boleh menggunakan asumsi sebagai keputusan final. |
| `NOT APPLICABLE` | Tidak relevan untuk API Gateway; alasan harus dicantumkan. |
| `DROPPED / OUT OF SCOPE` | Tidak boleh diimplementasikan pada prototype. |

---

# 1. Kontrol Dokumen dan Riwayat Versi

| Atribut | Nilai |
|---|---|
| Nama dokumen | API Gateway PRD |
| Document ID | `CAZKA-PRD-GW-001` |
| Repository | `api-gateway` |
| Component | API Gateway |
| Versi | `0.1` |
| Status | Draft for Review |
| Parent document | General & Engineering PRD v1.1 |
| API baseline | CAZKA API Schema |
| Auth reference | Auth Service PRD v0.8 |
| Template baseline | Individual Repository PRD Template v0.8 |
| Framework | Spring Cloud Gateway |
| Runtime environment | `development` |
| Port | `PENDING` (kandidat awal `8081`) |
| Application name | `api-gateway` |
| Database | NOT APPLICABLE; Gateway tidak memiliki database |
| Pemilik | Tim proyek CAZKA |
| Format | Markdown |

## 1.1 Riwayat Versi

| Versi | Tanggal | Perubahan | Status |
|---|---|---|---|
| 0.1 | 22 Nov 2026 | PRD individual pertama API Gateway berdasarkan General & Engineering PRD v1.1, API Schema, dan Auth Service PRD v0.8. | Draft for Review |

# 2. Referensi dan Source Artifacts

| Artefak | Versi/ID | Bagian yang digunakan | Catatan |
|---|---|---|---|
| General & Engineering PRD | v1.1 | Arsitektur, repository boundary, technology baseline, API convention, security, Request ID, timeout/retry, logging, AWS observability, configuration. | Parent baseline. |
| API Schema | `Teks yang ditempel (1).txt` | Seluruh public API `API-AUTH`, `API-REG`, `API-CORE`, `API-BIL`, `API-CRD`, `API-SES`, `API-TEL`, `API-ANL`. | Source of truth untuk method/path/owner/access. |
| Auth Service PRD | v0.8 | Auth API lifecycle, JWT-related configuration, access roles, pending issuer/audience/key distribution. | Token-validation contract dependency. |
| Auth ERD | CAZKA ERD v0.4 | Tidak ada table ownership Gateway. | Gateway tidak mengakses ERD tables. |
| Device Registry Service PRD | v0.1 | Public endpoint ownership Registry. | Gateway hanya proxy. |
| Core Service PRD | v0.1 | `API-CORE-01..02`. | Gateway tidak mengorkestrasi manual unlock/service status. |
| Billing Service PRD | v0.1 | `API-BIL-01..03`. | Gateway tidak mengelola tarif. |
| Card Service PRD | v0.1 | `API-CRD-01..02`; top-up dropped. | Gateway tidak mengelola saldo/kartu. |
| Session Service PRD | v0.1 | `API-SES-01..04`. | Gateway tidak mengelola session. |
| Telemetry Service PRD | v0.1 | `API-TEL-01`; threshold APIs dropped. | Gateway tidak memproses telemetry. |
| Analytics Service PRD | v0.1 | `API-ANL-01..04`. | Gateway tidak menghitung agregasi. |
| Infrastructure PRD | v0.1 | Spring Cloud Config Server dan secret source. | Gateway menggunakan Config Client. |
| Integration Test PRD | v0.1 | API contract, routing, security, failure, dan end-to-end tests. | Test strategy parent. |

## 2.1 Posisi API Gateway dalam Arsitektur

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
|  - Edge authentication    |
|  - Route selection        |
|  - Timeout/error mapping  |
|  - Access logging         |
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

Internal service-to-service API:
Core/service -> backend service directly through private service network
(Not exposed by public gateway routes)
```

# 3. Component Overview

API Gateway adalah edge component untuk seluruh HTTP API public dashboard CAZKA. Dashboard mengakses backend melalui Gateway, bukan langsung ke setiap microservice.

Gateway bertugas melakukan cross-cutting concern di sisi HTTP edge, antara lain:
- Public route matching dan forwarding.
- CORS handling.
- Request ID generation/propagation.
- Token authentication/validation pada edge sesuai konfigurasi Auth.
- Sanitization atas client-supplied identity headers.
- Timeout dan safe retry policy.
- Public gateway error response.
- Access/security logging dan distributed tracing propagation.
- Rate limiting hanya jika mekanisme dan threshold disepakati.

Gateway bukan backend business domain dan tidak memproses logika bisnis endpoint.

## 3.1 Tujuan

1. Menyediakan satu base URL HTTP bagi `cazka-dashboard`.
2. Meneruskan setiap public endpoint ke service pemilik yang benar.
3. Menolak request yang tidak autentik pada protected routes sebelum diteruskan.
4. Membiarkan login dan refresh flow berjalan tanpa access token.
5. Meneruskan bearer token ke service pemilik agar service tetap dapat memverifikasi authorization.
6. Menjamin domain service tetap menjadi enforcement point untuk role dan resource authorization.
7. Membuat atau meneruskan `X-Request-Id`.
8. Mengembalikan `X-Request-Id` yang sama pada response header.
9. Menerapkan CORS allowlist bagi dashboard.
10. Menjaga downstream response body/status sesuai kontrak ketika diteruskan.
11. Memberikan gateway-generated error dalam public response envelope CAZKA tanpa membocorkan detail internal.
12. Mengisolasi backend services dari akses public langsung.

## 3.2 Non-goals

- Login, password verification, refresh-token issuance, token revocation, dan logout business logic.
- User/role database atau session persistence.
- Business-level authorization dan resource ownership decision.
- CRUD station, locker, device, card, tariff, session, telemetry, analytics.
- RFID event processing dan Tap In/Tap Out orchestration.
- Wallet/payment/billing.
- MQTT broker/IoT communication.
- AWS IoT certificate provisioning.
- Database persistence.
- Menjadi service discovery platform.
- Menjadi konfigurasi/secret server; tugas itu milik repository `infrastructure`.
- Menyediakan file/documentation server.
- Menambahkan endpoint bisnis baru.

# 4. Responsibilities, Scope, dan Boundary

## 4.1 In Scope

1. Route public `/api/v1/**` ke service pemilik.
2. Menegakkan edge authentication pada protected public endpoints.
3. Membebaskan endpoint Auth login/refresh dari kewajiban access-token.
4. Meneruskan Authorization bearer token downstream.
5. Menghapus atau menimpa client-supplied identity headers yang tidak dipercaya.
6. Request ID generation/validation/propagation.
7. CORS preflight dan actual request policy.
8. Configurable route target URI.
9. Configurable connection/response timeouts.
10. Downstream error passthrough dan gateway error envelope.
11. Observability: Logback JSON, MDC, Micrometer, OpenTelemetry.
12. Public routing protections terhadap `/internal/v1/**`.
13. Preserve file-download responses seperti CSV pada API-SES-02.
14. Configure route ordering untuk overlapping prefixes.

## 4.2 Out of Scope

| Area | Owner | Boundary Gateway |
|---|---|---|
| User account/password/token issue/refresh/revoke | Auth Service | Gateway hanya memvalidasi access token untuk edge authentication. |
| Role/resource authorization | Domain service pemilik endpoint | Gateway tidak menjadi satu-satunya authorization enforcement point. |
| Station/locker/device CRUD | Device Registry | Route and forward only. |
| Manual unlock/service status | Core Service | Tidak mengirim MQTT command secara mandiri. |
| Tariff management/calculation | Billing Service | Tidak mengubah atau menghitung tarif. |
| RFID card/status/balance/payment | Card Service | Tidak membaca saldo atau memproses payment. |
| Session lifecycle/tap event | Session Service/Core | Tidak mengubah status session. |
| Electrical telemetry/power curve | Telemetry Service | Tidak menyimpan time-series. |
| Revenue/energy/utilization analytics | Analytics Service | Tidak menghitung summary. |
| Backend internal API | Service-to-service private network | Tidak dipublikasikan melalui route public. |
| MQTT | AWS IoT Core | Bukan HTTP Gateway traffic. |
| Central YAML/secrets | Spring Cloud Config Server pada `infrastructure` | Gateway adalah Config Client. |

## 4.3 Data Ownership

<badge color="success">Tidak memiliki tabel bisnis</badge>

| Resource | Ownership |
|---|---|
| PostgreSQL tables | NOT APPLICABLE |
| User/token persistence | Auth Service |
| Business data | Domain service pemiliknya |
| Gateway runtime configuration | Spring Cloud Config Server |
| Access logs/metrics/traces | AWS observability platform; bukan tabel bisnis |
| Request correlation ID | Generated/propagated per HTTP request; tidak dipersist sebagai business record |

Gateway tidak boleh membuka JDBC connection ke database `cazka`. Walaupun seluruh backend memakai satu PostgreSQL database, Gateway tidak diberi hak baca/tulis ke tabel apa pun.

## 4.4 Consumer dan Provider

| Consumer/provider | Arah | Kapabilitas |
|---|---|---|
| `cazka-dashboard` | Dashboard → Gateway | Mengakses semua public API dengan satu base URL. |
| Auth Service | Gateway ↔ Auth | Login/refresh/logout/me routes dan token validation integration sesuai keputusan. |
| Domain microservices | Gateway → service | Menerima public request yang sudah diroute. |
| Spring Cloud Config Server | Config Server → Gateway client | Memberi YAML, non-secret configuration, dan resolved config properties yang diperlukan. |
| CloudWatch Agent / AWS observability | Gateway → collector/backend | Mengumpulkan logs, metrics, traces. |
| ESP32 / AWS IoT Core | Tidak melalui Gateway | MQTT tetap di IoT path. |

# 5. Public Route Map

Semua route berikut berasal dari API Schema. Gateway harus melakukan path/method matching dan meneruskan request ke service provider tanpa mengubah public method/path.

## 5.1 Route Table

| Domain/service | Public API | Method dan path | Target service | Edge authentication |
|---|---|---|---|---|
| Auth | `API-AUTH-01` | `POST /api/v1/auth/login` | `auth-service` | Public/unauthenticated |
| Auth | `API-AUTH-02` | `POST /api/v1/auth/refresh` | `auth-service` | Public/refresh-token flow |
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
| Registry | `API-REG-09` | `GET /api/v1/registry/audit-logs` | `device-registry-service` | Protected |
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

`API-CRD-03` top-up, `API-TEL-02/03` threshold APIs, dan endpoint dropped lainnya tidak boleh mempunyai route aktif.

## 5.2 Prefix Route Proposal

Prefix berikut adalah grouping untuk route configuration, bukan perubahan public endpoint:

| Route grouping | Path predicate | Target |
|---|---|---|
| `auth-routes` | `/api/v1/auth/**` | `auth-service` |
| `registry-station-routes` | `/api/v1/stations` dan `/api/v1/stations/**` | `device-registry-service`, kecuali route yang lebih spesifik milik Session |
| `registry-locker-routes` | `/api/v1/lockers/**` untuk endpoint Registry yang tercantum | `device-registry-service`, kecuali endpoint Core yang lebih spesifik |
| `registry-device-routes` | `/api/v1/devices/**` | `device-registry-service` |
| `registry-audit-routes` | `/api/v1/registry/audit-logs` | `device-registry-service` |
| `core-locker-routes` | `/api/v1/lockers/*/manual-unlock` dan `/api/v1/lockers/*/service-status` | `core-service` |
| `billing-routes` | `/api/v1/tariffs/**` | `billing-service` |
| `card-routes` | `/api/v1/cards/**` | `card-service` |
| `session-routes` | `/api/v1/sessions/**` | `session-service` |
| `session-realtime-locker-routes` | `/api/v1/stations/*/realtime-states` | `session-service` |
| `telemetry-routes` | `/api/v1/telemetry/sessions/**` | `telemetry-service` |
| `analytics-routes` | `/api/v1/analytics/**` | `analytics-service` |

## 5.3 Route Precedence — Mandatory

Ada overlapping path prefixes yang wajib ditangani.

### Conflict A: Locker Registry vs Core

- Registry: `GET/PATCH /api/v1/lockers/{lockerId}` family.
- Core: `POST /api/v1/lockers/{lockerId}/manual-unlock`.
- Core: `PATCH /api/v1/lockers/{lockerId}/service-status`.
- Registry: `POST /api/v1/lockers/{lockerId}/replace-device`.

Gateway harus membuat matcher yang spesifik untuk Core API-CORE-01/02 sebelum matcher Registry `/api/v1/lockers/**`, sementara Registry replace-device tetap diroute ke Registry.

Jangan menggunakan satu generic `/api/v1/lockers/**` route ke satu service karena akan salah mengarahkan API-CORE-01/02.

### Conflict B: Station Registry vs Session Realtime State

- Registry: `GET /api/v1/stations/{stationId}/lockers`.
- Session: `GET /api/v1/stations/{stationId}/realtime-states`.

Gateway harus membuat matcher spesifik `/realtime-states` ke `session-service` sebelum generic station routes ke `device-registry-service`.

### Route Matching Rules

1. Exact path/method match digunakan bila endpoint bersinggungan.
2. Path yang lebih spesifik harus memiliki precedence lebih tinggi.
3. Route umum tidak boleh menelan route service lain.
4. Route harus menyertakan HTTP method restriction, bukan hanya path, bila dibutuhkan untuk mencegah ambiguity.
5. Gateway startup/route test harus gagal jika terdapat overlapping predicate yang tidak ditangani.
6. Request ke public path yang tidak terdaftar menghasilkan not-found response; jangan meneruskan ke default service secara implisit.

# 6. Authentication dan Authorization Boundary

## 6.1 Authentication at Edge

Gateway memvalidasi access token pada protected route sebelum meneruskan request.

Public auth routes:
- `POST /api/v1/auth/login`
- `POST /api/v1/auth/refresh`

Protected auth routes:
- `POST /api/v1/auth/logout`
- `GET /api/v1/auth/me`

Semua public route non-auth yang tercantum di route map memerlukan bearer access token yang valid.

Validation behavior:
- Token harus memiliki signature valid berdasarkan verification material yang dipercaya.
- Token expired harus ditolak.
- Token dengan format/claim wajib tidak valid harus ditolak sesuai Auth security contract.
- Gateway tidak boleh menerima JWT yang tidak ditandatangani atau signature validation dinonaktifkan.
- Algoritma, issuer, audience, claim names, key distribution, dan rotation harus identik dengan Auth Service.
- Jangan hard-code HMAC secret atau private key pada Gateway.

## 6.2 Token Validation Dependency

Auth Service PRD v0.8 memuat usulan access token 900 detik/15 menit dan refresh token 604800 detik/7 hari. Keputusan final tentang JWT issuer/audience/claims, key publication/distribution, verification key rotation, serta exact decoder configuration masih memerlukan reconciliation.

| Aspek | Status | Gateway requirement |
|---|---|---|
| Access token TTL | 900 detik / 15 menit (proposal disetujui pada Auth PRD) | Gateway harus menghormati expiry claim; jangan memperpanjang lifetime. |
| Refresh token TTL | 7 hari (proposal disetujui pada Auth PRD) | Refresh token bukan bearer access token untuk public business routes. |
| JWT signing algorithm | Auth PRD mengusulkan RS256; cek approval final | Gateway menerima hanya algoritma yang eksplisit diizinkan. |
| Verification key | Key distribution/rotation pending | Gateway harus menerima public verification key/JWK dari trusted configuration path setelah mekanisme final dipilih. |
| Issuer | PENDING | Jangan mengasumsikan issuer string. |
| Audience | PENDING | Jangan mengasumsikan audience string. |
| Required claims | PENDING | Jangan mengarang claim names selain yang telah final. |
| Revocation/disabled-user effect | PENDING | Gateway tidak boleh mengklaim token langsung revoked bila mekanisme belum tersedia. |

**Catatan:** API Gateway bukan token issuer. Token hanya diterbitkan, diperbarui, dan dicabut melalui Auth Service sesuai API-AUTH contract.

## 6.3 Authorization Boundary

Gateway melakukan authentication gate, tetapi role/resource authorization tetap menjadi tanggung jawab service pemilik API.

Contoh:
- `API-REG-02` hanya OWNER menurut API Schema; Registry harus menolak OPERATOR.
- `API-BIL-03` hanya OWNER; Billing harus memeriksa role.
- `API-REG-09` tercantum OWNER; Registry tetap memeriksa izin.
- `API-CRD-02` OWNER dan OPERATOR; Card Service memeriksa access.
- `API-CORE-01/02` OWNER dan OPERATOR; Core memeriksa access.

Aturan:
1. Gateway tidak menggantikan role enforcement downstream.
2. Gateway tidak menyimpulkan permission resource hanya dari URL.
3. Gateway meneruskan bearer access token ke domain service.
4. Domain service memvalidasi signature/claims atau menggunakan trusted identity propagation sesuai security design yang disepakati.
5. Jika menggunakan trusted identity headers dari Gateway, Gateway wajib menghapus nilai client-supplied terlebih dahulu; cara propagasi claim tersebut masih PENDING dan tidak boleh ditambahkan sebelum ada standard bersama.
6. Jangan membuat sistem dua sumber role policy yang berbeda di Gateway dan domain services.

## 6.4 Identity Header Trust

Client tidak boleh menentukan identitasnya melalui header seperti:
- `X-User-Id`
- `X-Username`
- `X-User-Role`
- `X-Authenticated-User`

Gateway harus:
- Menghapus header tersebut dari incoming public requests atau menimpanya menggunakan trusted validated principal.
- Tidak meneruskan nilai client-supplied sebagai trusted identity.
- Tidak menambahkan role/user claims berdasarkan token yang belum diverifikasi.
- Meneruskan `Authorization` sesuai desain domain-service validation.
- Membatasi log agar tidak menyimpan token.

Exact trusted header contract antara Gateway dan downstream service berstatus `PENDING`; jangan membuat header baru sepihak.

# 7. Request ID dan Distributed Tracing

## 7.1 X-Request-Id

General & Engineering PRD menetapkan:
- Gateway meneruskan incoming `X-Request-Id` atau membuat ID jika tidak ada.
- ID yang sama diteruskan ke downstream service.
- ID dikembalikan di response header.
- JSON body tidak perlu diubah.

Alur:
1. Terima `X-Request-Id`.
2. Jika tidak ada, generate identifier.
3. Jika ada, validasi agar aman untuk logging/header propagation.
4. Set ID pada request exchange context.
5. Forward ID ke downstream.
6. Masukkan ID ke Logback MDC.
7. Set ID yang sama di response header, termasuk gateway-generated error response jika memungkinkan.

Exact format/maximum length/character allowlist `X-Request-Id` belum ditetapkan; validation policy harus ditentukan konsisten pada Gateway dan backend.

## 7.2 W3C Trace Context

- Propagate `traceparent`/`tracestate` bila tersedia dan valid.
- Gunakan OpenTelemetry instrumentation.
- `X-Request-Id` berbeda dari `traceId`; keduanya tidak saling menggantikan.
- Trace ID tidak boleh dipakai sebagai business idempotency key.
- Gateway harus membuat server span untuk incoming HTTP request dan client span untuk downstream call.
- Sampling policy dan retention backend mengikuti observability configuration.

# 8. CORS dan HTTP Edge Policy

## 8.1 CORS

Gateway menjadi tempat central CORS untuk browser-origin requests ke public API.

Aturan:
- Hanya allow origin dashboard yang telah disetujui.
- Jangan menggunakan wildcard origin bersama `allowCredentials=true`.
- Izinkan method yang digunakan API: GET, POST, PATCH, PUT/DELETE hanya bila ada kontrak aktif yang memerlukannya, serta OPTIONS untuk preflight.
- Allow headers minimal: `Authorization`, `Content-Type`, `X-Request-Id`, dan header standar yang memang digunakan.
- Expose response header `X-Request-Id`; `Content-Disposition` juga perlu diekspos untuk CSV export bila dashboard membutuhkannya.
- Preflight OPTIONS tidak memerlukan bearer token.
- CORS bukan authentication/authorization; direct non-browser clients tetap harus melewati security.
- Downstream services sebaiknya tidak menerapkan CORS policy yang saling bertentangan jika public browser access hanya melalui Gateway.

**PENDING:** exact dashboard origin (development URL), allowed origin list, `allowCredentials`, maximum age, dan final allowed headers/methods.

## 8.2 HTTP Header Handling

Gateway harus:
- Mempertahankan `Authorization` setelah edge validation sesuai downstream policy.
- Mempertahankan `Content-Type`, `Accept`, `Accept-Language` bila digunakan, `X-Request-Id`, dan trace context.
- Tidak meneruskan hop-by-hop headers secara manual; gunakan perilaku proxy framework dan test.
- Menghindari trust terhadap `Host`, `Forwarded`, `X-Forwarded-*`, dan client IP headers dari sumber yang tidak dipercaya.
- Normalisasi forwarded headers hanya dari trusted proxy configuration.
- Jangan mengekspos internal hostnames/URIs dalam response body.
- Jangan menghapus `Content-Disposition`, `Content-Length` bila valid, atau `Content-Type` response binary/CSV saat proxy.

## 8.3 CSV/Streaming

Untuk `API-SES-02`:
- Gateway harus mampu melakukan proxy CSV download.
- Pertahankan response `Content-Type: text/csv` dan `Content-Disposition`/filename sesuai provider response.
- Jangan mem-parsing file CSV sebagai JSON.
- Hindari buffering seluruh file di memory tanpa alasan.
- Error downstream tetap diperlakukan sebagai error response, bukan file unduhan sukses.

# 9. Downstream Routing dan Service Target Configuration

## 9.1 Target URI

Gateway tidak boleh hard-code IP address/host target service.

Setiap service target URI disediakan sebagai configuration property oleh Spring Cloud Config, misalnya:
- `CAZKA_AUTH_SERVICE_URI`
- `CAZKA_REGISTRY_SERVICE_URI`
- `CAZKA_CORE_SERVICE_URI`
- `CAZKA_BILLING_SERVICE_URI`
- `CAZKA_CARD_SERVICE_URI`
- `CAZKA_SESSION_SERVICE_URI`
- `CAZKA_TELEMETRY_SERVICE_URI`
- `CAZKA_ANALYTICS_SERVICE_URI`

Nama di atas adalah proposed configuration keys untuk route targets, bukan endpoint/API contract.

Nilai aktual (contoh scheme/host/port), hostname topology, dan apakah memakai service discovery atau direct URI belum diputuskan. Jangan mengasumsikan Docker Compose hostnames, Kubernetes service DNS, atau cloud endpoint sebagai keputusan final.

## 9.2 Route URI Requirements

- Gunakan `http` atau `https` sesuai private service transport policy; final requirement PENDING.
- Service target harus reachable hanya dari network/backend trust boundary yang sesuai.
- Gateway tidak boleh menjadi akses publik langsung ke internal management port.
- Gateway tidak boleh mengubah path public API saat forward kecuali API Schema mendefinisikan path transformation; saat ini tidak ada rewrite yang disetujui.
- Query string dan path parameters diteruskan tanpa perubahan semantik.
- Request body diteruskan ke service provider; Gateway tidak mengubah field business payload.
- Route ID harus stabil dan teridentifikasi dalam logs/traces.

## 9.3 Route Definition Source

Spring Cloud Gateway route definitions dapat disimpan dalam central YAML via Spring Cloud Config. Rekomendasi:
- Pisahkan route definition dan cross-cutting filter configuration dari class Java.
- Gunakan route ID unik.
- Pisahkan public authentication rules dari route destination.
- Hindari menaruh credentials/secret value pada route YAML.
- Route config yang invalid harus membuat startup/readiness gagal dengan error yang jelas, bukan mengalihkan traffic ke target default yang salah.

# 10. Timeout, Retry, dan Resilience

## 10.1 Timeout

Semua connect timeout dan response/read timeout harus berasal dari Config Server/YAML.

Properties konseptual:
- Per-route connect timeout.
- Per-route response timeout.
- Global default timeout.
- Longer timeout untuk CSV export bila benar-benar diperlukan.
- Timeout per downstream service bila karakteristik operasinya berbeda.

**PENDING:** angka timeout final per service/route. Jangan menetapkan nilai numerik baru pada source code.

## 10.2 Retry Policy

General convention membatasi retry hingga maksimal tiga percobaan awal untuk transient failure dengan exponential backoff. Gateway harus menerapkannya secara hati-hati:

| Request type | Default retry behavior |
|---|---|
| GET read-only API | Retry dapat diaktifkan untuk transient network/5xx setelah policy final, maksimum 3 attempts termasuk original atau definisi attempt counter yang disepakati. |
| POST create/register | Jangan retry otomatis tanpa idempotency guarantee. |
| POST charge/payment | Jangan retry secara blind; bila retry diizinkan, key harus sama dan Card Service tetap menjadi idempotency owner. |
| POST manual unlock | Jangan retry blind karena dapat mengirim command fisik berulang; Core/device handling menjadi authority. |
| PATCH service/locker/tariff | Jangan retry tanpa idempotent update semantics atau idempotency guarantee. |
| Login/refresh/logout | Hindari retry otomatis yang mengubah token/session lifecycle kecuali endpoint/provider menyatakan aman. |

Gateway tidak boleh mengubah `idempotencyKey`, generate key pengganti, atau menghapus key dari body. Retry policy tidak boleh mengakibatkan efek bisnis ganda.

## 10.3 Circuit Breaker

- Circuit breaker/bulkhead tidak diwajibkan oleh baseline saat ini.
- Dapat ditambahkan jika terdapat kebutuhan availability yang jelas.
- Jika digunakan, state/counters harus diamati dan fallback tidak boleh menyajikan data bisnis palsu.
- Threshold, open duration, half-open test, dan fallback behavior masih `PENDING`.
- Tidak boleh mengembalikan fabricated successful response ketika downstream tidak tersedia.

## 10.4 Request Size and Rate Limits

- Request body size limits harus dikonfigurasi, tidak hard-coded.
- Ukuran maksimum upload/download belum perlu ditetapkan jika API tidak memuat upload besar.
- Rate limiting di edge hanya diaktifkan setelah storage/algorithm dan thresholds disepakati.
- Login rate limiting merupakan requirement keamanan Auth; pembagian enforcement antara Auth Service dan Gateway perlu diselaraskan agar tidak hanya mengandalkan satu titik.
- Jangan mengasumsikan Redis karena Redis belum termasuk stack yang disetujui.
- Request rate limits, per-route limits, IP/user dimensions, dan behavior `429` masih PENDING.

# 11. Response dan Error Handling

## 11.1 Downstream Response Passthrough

Jika downstream merespons:
- Pertahankan HTTP status.
- Pertahankan response public envelope.
- Pertahankan `code`, `message`, `data` atau `errors`.
- Pertahankan timestamp dan response fields.
- Jangan mengganti error code domain menjadi generic Gateway error.
- Jangan memodifikasi data bisnis di response.
- Tambahkan/pastikan `X-Request-Id` response header.

## 11.2 Gateway-Generated Errors

Gateway dapat menghasilkan error sebelum request mencapai downstream, misalnya:
- Invalid/missing access token.
- Unsupported route/method.
- Request terlalu besar.
- CORS rejection (browser handles response visibility).
- Downstream unavailable.
- Downstream timeout.
- Unexpected gateway processing error.

Response harus menggunakan public envelope:

```json
{
  "success": false,
  "code": "GATEWAY_ERROR_CODE",
  "message": "Pesan error yang aman untuk client.",
  "errors": null,
  "timestamp": "2026-11-22T00:00:00Z"
}
```

`GATEWAY_ERROR_CODE` pada contoh di atas adalah placeholder, bukan error code final.

**PENDING:** catalog untuk gateway-specific error codes dan HTTP mapping. Jangan menambah code yang belum direview ke API Schema tanpa reconciliation.

## 11.3 Error Mapping Principles

| Kondisi | HTTP behavior | Response rule |
|---|---|---|
| No/invalid/expired access token on protected route | 401 | Gateway-generated public envelope; exact code mengikuti Auth/API error catalog. |
| Valid authentication but role not permitted | Domain service returns 403 | Preserve downstream response. |
| No matching public route | 404 | Gateway-generated public envelope; exact code PENDING. |
| Downstream connection failure | 502/503 sesuai failure classification | Generic safe gateway envelope; no host/stack trace. |
| Downstream response timeout | 504 | Generic safe gateway envelope; code PENDING. |
| Downstream validation/business error | Provider-defined 4xx | Pass through unchanged. |
| Downstream server error | Provider-defined 5xx | Pass through status/code/body unchanged unless unsafe malformed response must be normalized. |
| Unexpected gateway filter exception | 500 | Safe error envelope; correlation ID included in header. |

Gateway-generated error body tidak boleh menyertakan:
- Stack trace.
- Internal service hostname/IP.
- Database error/SQL.
- Credential or token values.
- AWS secret/config values.
- Filter implementation details.

# 12. Functional Requirements

| Requirement ID | Requirement | Priority | Acceptance criteria |
|---|---|---|---|
| FR-GW-01 | Single public entry point | MUST | Dashboard mengakses seluruh public backend melalui Gateway. |
| FR-GW-02 | Route public APIs | MUST | Seluruh active API-AUTH/REG/CORE/BIL/CRD/SES/TEL/ANL diroute ke provider yang benar. |
| FR-GW-03 | Route precedence | MUST | Overlapping `/lockers/**` dan `/stations/**/realtime-states` diarahkan ke service yang benar. |
| FR-GW-04 | Edge authentication | MUST | Protected routes menolak missing/invalid/expired access token. |
| FR-GW-05 | Public auth routes | MUST | Login dan refresh dapat dipanggil tanpa access token; refresh token tetap divalidasi Auth Service. |
| FR-GW-06 | Auth propagation | MUST | Bearer access token diteruskan ke downstream sesuai trust design. |
| FR-GW-07 | Authorization boundary | MUST | Domain service tetap melakukan role/resource authorization. |
| FR-GW-08 | Request ID | MUST | Forward existing or generate `X-Request-Id`; return same value in response header. |
| FR-GW-09 | Trace propagation | MUST | Propagate W3C trace context and instrument gateway spans. |
| FR-GW-10 | CORS | MUST | Hanya approved dashboard origin/method/header yang diizinkan. |
| FR-GW-11 | Internal API isolation | MUST | `/internal/v1/**` tidak dapat diakses dari public Gateway. |
| FR-GW-12 | MQTT separation | MUST | Gateway tidak menerima/routing AWS IoT MQTT topics. |
| FR-GW-13 | Response passthrough | MUST | Downstream body/status/error code tidak berubah secara tidak perlu. |
| FR-GW-14 | Gateway error envelope | MUST | Gateway-generated error mengikuti public envelope dan tidak bocorkan internal detail. |
| FR-GW-15 | Config-driven route URI | MUST | Service target URI berasal dari YAML/Cloud Config, bukan hard-code. |
| FR-GW-16 | Timeout handling | MUST | Connect/read timeout configurable per route/global. |
| FR-GW-17 | Safe retry | MUST | Tidak ada blind retry atas mutating/financial/physical side-effect requests. |
| FR-GW-18 | CSV streaming | MUST | API-SES-02 response dapat diteruskan tanpa merusak file headers/content. |
| FR-GW-19 | Header sanitization | MUST | Client-supplied identity headers tidak dipercaya/ditimpa. |
| FR-GW-20 | No business persistence | MUST | Gateway tidak terhubung ke PostgreSQL dan tidak mempunyai migration. |
| FR-GW-21 | Observability | MUST | Logs, metrics, traces tersedia dengan sensitive-data masking. |
| FR-GW-22 | Route contract validation | MUST | Automated tests mendeteksi missing/overlapping/incorrect route mapping. |

# 13. Architecture dan Dependencies

## 13.1 Architecture Style

API Gateway menggunakan Spring Cloud Gateway sebagai edge proxy dengan filter chain.

```text
HTTP Request
    |
    v
Request ID Filter
    |
    v
CORS Processing
    |
    v
Public Route Match
    |
    v
Authentication Filter
    |
    v
Trusted Header Sanitization
    |
    v
Route-specific Timeout / Retry Policy
    |
    v
Downstream Service
    |
    v
Response / Error Filter
    |
    v
X-Request-Id Response Header
    |
    v
HTTP Response
```

Urutan filter aktual harus memperhatikan Spring Security filter chain, CORS preflight, request correlation, dan route matching; diagram ini menunjukkan logical responsibilities, bukan urutan class-level final.

## 13.2 Dependencies

| Dependency | Penggunaan | Status |
|---|---|---|
| Java 25 | Backend language | DISETUJUI |
| Spring Boot 4.1.1 | Runtime/framework | DISETUJUI |
| Spring Cloud Gateway | Gateway routing/filter | DISETUJUI |
| Spring Security | Security filter chain | Rekomendasi sesuai security convention |
| OAuth2 Resource Server/JWT validation | Validate bearer access JWT | Mechanism/detail compatibility PENDING Auth key contract |
| Spring Cloud Config Client | Remote YAML/config values | DISETUJUI |
| Logback + SLF4J | Structured JSON logs | DISETUJUI |
| Micrometer | Gateway/server/client metrics | DISETUJUI |
| OpenTelemetry | Distributed traces | DISETUJUI |
| CloudWatch Agent | OTLP collection | DISETUJUI |
| CloudWatch Logs/Metrics, X-Ray | Observability backend | DISETUJUI |
| Redis | Distributed rate limiting | NOT APPROVED / PENDING; do not add by assumption |
| PostgreSQL/JPA | NOT APPLICABLE | No business persistence |

Exact Spring Cloud release train/BOM compatibility with Spring Boot 4.1.1 must be locked in Maven dependency management after compatibility verification. Do not independently choose incompatible Spring Cloud versions.

# 14. Engineering Implementation Convention

## 14.1 Package/Folder Structure

Recommended structure:

```text
api-gateway/
├── README.md
├── pom.xml
├── mvnw
├── mvnw.cmd
├── src/
│   ├── main/
│   │   ├── java/com/cazka/gateway/
│   │   │   ├── ApiGatewayApplication.java
│   │   │   ├── config/
│   │   │   │   ├── GatewayRouteConfiguration.java
│   │   │   │   ├── SecurityConfiguration.java
│   │   │   │   ├── CorsConfiguration.java
│   │   │   │   ├── ObservabilityConfiguration.java
│   │   │   │   └── TimeoutConfiguration.java
│   │   │   ├── filter/
│   │   │   │   ├── RequestIdGlobalFilter.java
│   │   │   │   ├── TrustedHeaderSanitizationFilter.java
│   │   │   │   ├── ResponseRequestIdFilter.java
│   │   │   │   └── GatewayErrorHandlingFilter.java
│   │   │   ├── security/
│   │   │   │   ├── AccessTokenAuthenticationConverter.java
│   │   │   │   ├── JwtAuthenticationEntryPoint.java
│   │   │   │   └── JwtAccessDeniedHandler.java
│   │   │   ├── routing/
│   │   │   │   ├── PublicRouteCatalog.java
│   │   │   │   └── RouteOrderPolicy.java
│   │   │   ├── observability/
│   │   │   │   ├── GatewayLogContext.java
│   │   │   │   └── GatewayMetricsConfiguration.java
│   │   │   └── common/
│   │   │       ├── error/
│   │   │       ├── response/
│   │   │       └── headers/
│   │   └── resources/
│   │       ├── application.yml
│   │       └── logback-spring.xml
│   └── test/
│       └── java/com/cazka/gateway/
│           ├── routing/
│           ├── security/
│           ├── filter/
│           ├── cors/
│           ├── error/
│           └── integration/
└── .gitignore
```

Struktur ini adalah rekomendasi awal. Spring Cloud Gateway route definitions dapat ditempatkan dalam YAML Config Server bila tim memilih central route configuration. Java packages tetap digunakan untuk filter/configuration yang membutuhkan custom behavior.

## 14.2 Package Responsibilities

| Package | Tanggung jawab | Batas |
|---|---|---|
| `config` | Spring Security, CORS, route config, timeout, observability bean setup. | Tidak menyimpan business rules. |
| `filter` | Request ID, trusted-header sanitization, safe response/error behavior. | Tidak memproses business payload. |
| `security` | JWT resource server support dan 401/403 handling. | Tidak menerbitkan token atau menyimpan refresh token. |
| `routing` | Route ID catalog dan precedence policy/tests. | Tidak mengubah business endpoint path. |
| `observability` | MDC/correlation context, gateway metrics. | Tidak log token/body sensitif. |
| `common` | Common error DTO/value helper dan safe header utilities. | Tidak menjadi shared domain layer seluruh services. |

## 14.3 Class/Module Responsibilities

| Class/module | Tanggung jawab | Boleh bergantung pada | Tidak boleh dilakukan |
|---|---|---|---|
| `ApiGatewayApplication` | Bootstrap Gateway. | Spring Boot. | Membuat business service. |
| `GatewayRouteConfiguration` | Mendaftarkan route definitions/IDs dan destination config. | Spring Cloud Gateway route APIs/config. | Hard-code environment hostnames. |
| `RouteOrderPolicy` | Menjaga precedence untuk overlapping route rules. | Route catalog/config. | Mengubah provider ownership. |
| `SecurityConfiguration` | Menentukan public/protected route matchers dan resource-server config. | Spring Security. | Login/password/refresh implementation. |
| `RequestIdGlobalFilter` | Resolve/generate request ID, attach to exchange/MDC and downstream headers. | Header/time/id utility. | Menaruh ID dalam response JSON body. |
| `ResponseRequestIdFilter` | Menambahkan `X-Request-Id` ke response. | Correlation context. | Menghasilkan ID baru jika request ID sudah valid. |
| `TrustedHeaderSanitizationFilter` | Menghapus client-supplied identity headers dan mencegah spoofing. | Header allow/deny list. | Mempercayai header dari internet sebagai identity. |
| `JwtAuthenticationConverter` | Convert verified JWT claims ke authentication principal bila required. | Verified JWT. | Memvalidasi token tanpa signature verification. |
| `JwtAuthenticationEntryPoint` | Menghasilkan safe 401 envelope. | Gateway error mapper. | Mengekspos validation details/token value. |
| `JwtAccessDeniedHandler` | Menangani access denied dari Gateway security chain. | Gateway error mapper. | Menggantikan downstream role checks. |
| `GatewayErrorHandlingFilter` | Normalisasi error yang dibuat Gateway dan mapping transport errors. | Common error response. | Mengubah domain error valid dari provider. |
| `CorsConfiguration` | Allowlist origin/method/header/exposed response header. | Config values. | Wildcard plus credentials. |
| `TimeoutConfiguration` | Resolve global/per-route timeouts. | Config properties. | Hard-code timeout. |
| `GatewayMetricsConfiguration` | Instrument gateway route/request/latency/errors. | Micrometer. | High-cardinality identifiers as metric labels. |
| `GatewayLogContext` | Safe logging fields and MDC context. | SLF4J/MDC. | Log bearer/cookies/body/secret. |

Class names are implementation proposals; responsibilities and trust boundaries are mandatory. Names may change while these duties remain explicit.

## 14.4 Design Patterns

| Pattern | Penerapan | Alasan/batas |
|---|---|---|
| Gateway/Proxy | Single HTTP entry and downstream forwarding. | Centralize edge concerns without centralizing business logic. |
| Filter Chain | Security, Request ID, header sanitation, CORS, errors. | Cross-cutting behavior. |
| Adapter | JWT principal/claim adapter if required by downstream trust contract. | Isolate token claim representation. |
| Configuration-driven routing | Service target and route predicates from YAML. | Avoid hard-coded environment network addresses. |
| Dependency Injection | Constructor injection for custom components. | Backend standard. |

Do not add Repository, JPA, Strategy, Factory, or domain service patterns without a real gateway-specific need.

## 14.5 DTO and Serialization

- Gateway is primarily a proxy; it should not duplicate all downstream request/response DTO classes.
- Custom gateway-generated error response uses normal Java class DTO, not record.
- Downstream response payload should be relayed without unnecessary deserialization/reserialization.
- Do not create DTO mapping for every API simply to standardize provider responses; public envelope already comes from services.
- Keep request body unchanged except unavoidable safe transport behavior.
- No money calculations or business numeric conversion occur in Gateway.

## 14.6 Dependency Direction

- `routing` depends on Gateway framework/config.
- `filter` depends on exchange/header abstractions and common utilities.
- `security` depends on Spring Security/resource server configuration.
- `common` must not depend on domain microservice packages.
- Gateway must not depend on JPA Entities or repository classes from any domain microservice.
- Gateway must not import service-specific domain modules into this repository.

# 15. Configuration dan Spring Cloud Config

## 15.1 Single Runtime Environment

Runtime environment resmi hanya `development`. `local` merupakan cara developer menjalankan Gateway, bukan environment kedua.

## 15.2 YAML Example

```yaml
server:
  port: ${CAZKA_SERVER_PORT:8081}

spring:
  application:
    name: api-gateway
  threads:
    virtual:
      enabled: true
  cloud:
    gateway:
      routes:
        # Route definitions are centrally managed.
        # Specific locker/station routes must precede generic route groups.
        - id: core-manual-unlock
          uri: ${CAZKA_CORE_SERVICE_URI}
          predicates:
            - Path=/api/v1/lockers/*/manual-unlock
            - Method=POST

        - id: core-locker-service-status
          uri: ${CAZKA_CORE_SERVICE_URI}
          predicates:
            - Path=/api/v1/lockers/*/service-status
            - Method=PATCH

        - id: session-station-realtime-states
          uri: ${CAZKA_SESSION_SERVICE_URI}
          predicates:
            - Path=/api/v1/stations/*/realtime-states
            - Method=GET

        # Remaining service route definitions follow the approved route map.
  # Actual CORS and security property namespaces must be validated
  # against the selected Spring Cloud Gateway/Spring Security versions.

cazka:
  gateway:
    request-id:
      header-name: X-Request-Id
    cors:
      allowed-origins: ${CAZKA_DASHBOARD_ALLOWED_ORIGINS}
    downstream:
      auth-uri: ${CAZKA_AUTH_SERVICE_URI}
      registry-uri: ${CAZKA_REGISTRY_SERVICE_URI}
      core-uri: ${CAZKA_CORE_SERVICE_URI}
      billing-uri: ${CAZKA_BILLING_SERVICE_URI}
      card-uri: ${CAZKA_CARD_SERVICE_URI}
      session-uri: ${CAZKA_SESSION_SERVICE_URI}
      telemetry-uri: ${CAZKA_TELEMETRY_SERVICE_URI}
      analytics-uri: ${CAZKA_ANALYTICS_SERVICE_URI}
```

The YAML above is a configuration shape example, not a complete executable route catalog. Exact property namespaces, route definitions, and Spring Cloud Config import bootstrap syntax must be validated against the compatible dependency versions before implementation.

## 15.3 Configuration Keys

| Key | Purpose | Status |
|---|---|---|
| `CAZKA_SERVER_PORT` | Gateway port; candidate default 8081 | PENDING confirmation |
| `spring.application.name` | Must be `api-gateway` | DISETUJUI |
| `CAZKA_AUTH_SERVICE_URI` | Auth downstream URI | Required; actual URI PENDING |
| `CAZKA_REGISTRY_SERVICE_URI` | Registry downstream URI | Required; actual URI PENDING |
| `CAZKA_CORE_SERVICE_URI` | Core downstream URI | Required; actual URI PENDING |
| `CAZKA_BILLING_SERVICE_URI` | Billing downstream URI | Required; actual URI PENDING |
| `CAZKA_CARD_SERVICE_URI` | Card downstream URI | Required; actual URI PENDING |
| `CAZKA_SESSION_SERVICE_URI` | Session downstream URI | Required; actual URI PENDING |
| `CAZKA_TELEMETRY_SERVICE_URI` | Telemetry downstream URI | Required; actual URI PENDING |
| `CAZKA_ANALYTICS_SERVICE_URI` | Analytics downstream URI | Required; actual URI PENDING |
| `CAZKA_DASHBOARD_ALLOWED_ORIGINS` | Browser CORS origins | PENDING exact origin |
| JWT verification key/JWK config | Verify access JWT | Mechanism/source PENDING |
| `CAZKA_GATEWAY_CONNECT_TIMEOUT_MS` | Default connect timeout | PENDING value |
| `CAZKA_GATEWAY_RESPONSE_TIMEOUT_MS` | Default response timeout | PENDING value |
| Per-route timeout properties | Service-specific timeout | PENDING values |

## 15.4 Secret Handling

- Gateway is a Spring Cloud Config Client.
- It does not call AWS Secrets Manager directly.
- Secret/config values that Gateway actually needs must be resolved through Config Server according to the per-application access policy.
- Avoid putting database credentials in Gateway because it has no datasource.
- JWT verification public key is not a private signing secret, but distribution and rotation still must be controlled.
- Gateway never receives Auth private signing key.
- Do not store static AWS access key/secret in application.yml.
- Do not put secret values into route metadata, logs, Actuator, or exception messages.

# 16. Error Handling dan Status Response

## 16.1 Downstream Errors

- If a backend service returns a valid public API error envelope, Gateway forwards it unchanged with the status code and correlation header.
- Gateway must not hide service-specific error codes.
- Gateway must not change a provider's `ERR_INVALID_CREDENTIALS`, `ERR_VALIDATION_FAILED`, `ERR_INSUFFICIENT_BALANCE`, `ERR_SESSION_CONFLICT`, or other domain code into a generic proxy error.

## 16.2 Gateway Errors

Gateway-generated errors are only for failures that occur at the edge or during forwarding:
- Authentication rejection at edge.
- No public route/method.
- Downstream unreachable.
- Downstream timeout.
- Unexpected Gateway filter/transport error.

Response fields always follow the public envelope:
- `success`
- `code`
- `message`
- `errors`
- `timestamp`

Gateway error code catalog and exact status mappings remain PENDING API Schema reconciliation.

# 17. Security and Privacy

1. Public backend APIs are reachable through Gateway only.
2. Dashboard uses HTTPS/TLS to Gateway in any shared network context; local development scheme must not be confused with production transport.
3. Protected route authentication validates access JWT signature and expiry.
4. Login and refresh are the only unauthenticated Auth routes in the current API Schema; refresh token itself is verified by Auth Service.
5. Gateway does not publish or accept internal service endpoints under `/internal/v1/**`.
6. All downstream service targets must remain inside approved backend trust boundary.
7. Client-supplied identity/role headers are not trusted.
8. Do not return JWT validation internals, public key metadata, or claim values in errors.
9. Do not log Authorization/refresh token/cookies.
10. CORS origin allowlist must be explicit.
11. `Host`/forwarded headers must not be used for security decisions unless supplied by trusted upstream proxy.
12. Management/Actuator endpoints must be restricted and not routed through public API routes.
13. Gateway does not provide security isolation if backend service ports are publicly reachable; infrastructure/network policy must keep downstream private.
14. Domain authorization remains mandatory at every provider service even when Gateway authenticates the token.

# 18. Logging, Metrics, Tracing, dan Observability

Logging implementation: Logback + SLF4J, structured JSON, `logback-spring.xml`, and MDC.

## 18.1 Operation Logging Map

| Operation | Level | Safe fields | Must not log |
|---|---|---|---|
| `GATEWAY_REQUEST_RECEIVED` | INFO/DEBUG per log volume | requestId, routeId, method, sanitizedPath, clientCategory | Query secrets, auth headers, body |
| `GATEWAY_AUTH_SUCCESS` | DEBUG | requestId, routeId, subject reference if approved, outcome | JWT, full claims, token |
| `GATEWAY_AUTH_REJECTED` | WARN | requestId, routeId, errorCategory | Token value, password |
| `GATEWAY_ROUTE_FORWARD` | DEBUG/INFO | requestId, routeId, serviceName, method, durationMs | Internal secret URI credentials |
| `GATEWAY_DOWNSTREAM_FAILURE` | ERROR/WARN by condition | requestId, routeId, serviceName, status/errorCategory, durationMs | Stack trace to client, sensitive body |
| `GATEWAY_CORS_REJECTED` | WARN | requestId, origin category, request method | Cookies/token |
| `GATEWAY_RATE_LIMITED` | WARN | requestId, routeId, policyId | Sensitive user data |
| `GATEWAY_RESPONSE_COMPLETED` | DEBUG/INFO by policy | requestId, routeId, status, durationMs | Response body |
| `GATEWAY_UNHANDLED_EXCEPTION` | ERROR | requestId, routeId, exception type | Secret values and sensitive request data |

## 18.2 Structured JSON Fields

Common fields:
- `timestamp`
- `level`
- `service` = `api-gateway`
- `environment` = `development`
- `logger`
- `message`
- `requestId`
- `traceId`
- `spanId`
- `operation`
- `routeId`
- `httpMethod`
- `sanitizedPath`
- `downstreamService`
- `httpStatus`
- `durationMs`
- `outcome`
- `errorCode`

Do not include high-cardinality user/device/session identifiers as metrics dimensions. Logs may carry safe identifiers if there is a clear troubleshooting need and privacy approval.

## 18.3 Metrics

Micrometer metrics recommended:
- `cazka_gateway_http_requests_total`
- `cazka_gateway_http_request_duration`
- `cazka_gateway_http_errors_total`
- `cazka_gateway_downstream_requests_total`
- `cazka_gateway_downstream_duration`
- `cazka_gateway_downstream_timeouts_total`
- `cazka_gateway_downstream_connection_failures_total`
- `cazka_gateway_auth_rejections_total`
- `cazka_gateway_cors_rejections_total`
- `cazka_gateway_route_mismatch_total`
- `cazka_gateway_rate_limited_total` if rate limiting is approved.

Use low-cardinality dimensions:
- `routeId`
- `method`
- `statusClass`
- `downstreamService`
- `outcome`
- `environment`

Do not use raw path parameters, user ID, session ID, card ID, locker ID, or token as metric labels.

## 18.4 Tracing

- OpenTelemetry server spans for incoming requests.
- Client spans for downstream forwarding.
- Propagate W3C Trace Context.
- Add `X-Request-Id` to span/log context.
- Route/service names are low-cardinality span attributes.
- Do not capture Authorization header or full body in spans.
- AWS backend: CloudWatch Logs, CloudWatch Metrics, AWS X-Ray via CloudWatch Transaction Search; CloudWatch Agent as collector.
- Retention, sampling percentage, alert thresholds, SLO, RTO/RPO follow General PRD pending decisions.

# 19. Non-Functional Requirements

| ID | Category | Requirement | Validation |
|---|---|---|---|
| GW-NFR-01 | Availability | Public API traffic uses one Gateway entry point; downstream failures are reported clearly. | Integration tests. |
| GW-NFR-02 | Security | Protected public routes require valid access JWT. | Security test matrix. |
| GW-NFR-03 | Authorization | Provider service remains authoritative for role/resource access. | Cross-role contract tests. |
| GW-NFR-04 | Traceability | Request ID and trace context propagate to downstream. | Header/log/trace tests. |
| GW-NFR-05 | Routing correctness | Every active API route reaches correct owner. | Route contract tests. |
| GW-NFR-06 | Route isolation | Internal APIs and dropped endpoints are not public. | Negative route tests. |
| GW-NFR-07 | Response integrity | Downstream response status/body/header remain contract-compatible. | Proxy tests. |
| GW-NFR-08 | Resilience | Timeouts configured; no unsafe retries for side-effecting calls. | Timeout/retry tests. |
| GW-NFR-09 | Privacy | Logs/traces omit tokens, secrets, and sensitive bodies. | Log inspection tests. |
| GW-NFR-10 | Performance | Gateway overhead measured under expected prototype traffic. | Load test; numeric target PENDING. |
| GW-NFR-11 | Maintainability | Route definitions are configuration-driven and traceable to API IDs. | Route catalog/code review. |

Latency, throughput, concurrent connections, and availability numeric targets are not fixed in General PRD; they remain PENDING.

# 20. Testing Strategy dan Test Matrix

## 20.1 Unit Tests

Tools: JUnit 5 + Mockito (where applicable).

Test:
- Request ID filter.
- Request ID generation and validation.
- Header sanitization.
- Error response mapping.
- Route order validation.
- CORS policy parsing/configuration.
- Retry policy selection by HTTP method/route metadata.
- Safe logging sanitizer.

## 20.2 Spring Boot Integration Tests

- Start Gateway with mock downstream servers.
- Verify route predicate/method mapping.
- Verify path/query/body forwarding.
- Verify Authorization forwarding policy.
- Verify response body/header passthrough.
- Verify no database dependency.
- Verify Config Client bootstrap behavior in test fixture without live secret.
- Verify route configuration invalidity fails clearly.

## 20.3 API Contract/Route Tests

Semua active API IDs dalam Section 5 harus diuji:
- Public auth routes reach Auth.
- Every `API-REG` route reaches Registry.
- `API-CORE-01/02` reach Core despite `/lockers/**` overlap.
- Every `API-BIL` route reaches Billing.
- `API-CRD-01/02` reach Card; `API-CRD-03` absent.
- Every `API-SES` route reaches Session, including `/stations/{stationId}/realtime-states`.
- `API-TEL-01` reaches Telemetry; `API-TEL-02/03` absent.
- Every `API-ANL` route reaches Analytics.

## 20.4 Security Tests

| Test ID | Request | Expected |
|---|---|---|
| GW-SEC-01 | GET protected API without Authorization | 401 at Gateway. |
| GW-SEC-02 | Protected API with malformed token | 401 at Gateway. |
| GW-SEC-03 | Protected API with invalid signature | 401 at Gateway. |
| GW-SEC-04 | Protected API with expired token | 401 at Gateway. |
| GW-SEC-05 | API-AUTH-01 login without access token | Request reaches Auth. |
| GW-SEC-06 | API-AUTH-02 refresh without access token but with refreshToken body | Request reaches Auth; Auth validates refresh token. |
| GW-SEC-07 | Valid OPERATOR calls OWNER-only API-REG-02 | Gateway authenticates; Registry must return 403. |
| GW-SEC-08 | Client sends `X-User-Role: OWNER` while token is OPERATOR | Client header is removed/overwritten; Registry decision uses trusted identity/token. |
| GW-SEC-09 | Request to `/internal/v1/...` | Not exposed; 404/403 per Gateway policy. |
| GW-SEC-10 | Request to dropped endpoint API-TEL-02/03 | No route; not exposed. |
| GW-SEC-11 | Browser request from unapproved origin | CORS denies browser access. |
| GW-SEC-12 | Token in Authorization header | Never appears in logs/traces. |

## 20.5 Failure and Resilience Tests

| Test ID | Scenario | Expected |
|---|---|---|
| GW-FAIL-01 | Downstream connection refused | Safe 502/503 envelope; Request ID retained. |
| GW-FAIL-02 | Downstream response timeout | 504 envelope; no fabricated success. |
| GW-FAIL-03 | Downstream returns domain 400/401/403/404 | Original status and domain error code preserved. |
| GW-FAIL-04 | Auth Service unavailable for login | Gateway returns safe unavailable error; no fallback auth. |
| GW-FAIL-05 | Registry route overlap | Core and Registry endpoints reach correct targets. |
| GW-FAIL-06 | Session realtime route overlap | `/stations/{id}/realtime-states` reaches Session, while station locker list reaches Registry. |
| GW-FAIL-07 | CSV export | `API-SES-02` body and download headers preserved. |
| GW-FAIL-08 | Client sends no X-Request-Id | Gateway creates one and returns/forwards same value. |
| GW-FAIL-09 | Client sends valid X-Request-Id | Same ID propagated downstream/response. |
| GW-FAIL-10 | Mutating request downstream times out after possible side effect | No blind retry that can duplicate side effect. |
| GW-FAIL-11 | Config Server missing at cold start | Required configuration unavailable is handled as startup/readiness failure; no dummy routes/credentials. |
| GW-FAIL-12 | Gateway restart | Stateless routing/security behavior resumes from config; no business data recovery needed. |

## 20.6 E2E Tests

Through `cazka-dashboard`:
- Login → Auth.
- Load current user.
- View stations/lockers.
- View tariff.
- Register/list cards.
- View session list/detail/export.
- View realtime locker states.
- View power curve.
- View analytics pages.
- Manual unlock and service status operations reach Core.
- Role restrictions enforced by the provider service.

## 20.7 Test Environment

- Satu runtime environment `development`.
- Tests use mock downstream services or disposable test instances.
- No live secret/token/certificate/private key.
- Test JWT signing/verification material harus khusus test.
- No production resource or real customer data.
- No minimum code coverage threshold has been agreed.

# 21. Acceptance Criteria dan Definition of Done

Gateway PRD terpenuhi bila:

1. Seluruh active public API dari API Schema mempunyai route yang tepat.
2. Login dan refresh routes dapat diakses tanpa access token; protected routes menolak invalid/expired/missing access token.
3. JWT verification menggunakan key/claims configuration yang disepakati dengan Auth Service.
4. Role/resource authorization tetap dilakukan oleh provider service.
5. `X-Request-Id` diteruskan atau dibuat, dan muncul kembali di response header.
6. W3C trace context terpropagasi.
7. CORS hanya mengizinkan origin yang disetujui.
8. Overlapping routes untuk Locker/Core dan Station/Session tidak salah arah.
9. Internal `/internal/v1/**` tidak dapat diakses melalui public gateway.
10. Dropped endpoints tidak memiliki route aktif.
11. Downstream response body/status/code tidak berubah secara tidak perlu.
12. CSV export dapat diteruskan dengan headers yang benar.
13. Timeout dan retry policy configurable serta tidak mengulang unsafe side effects.
14. Gateway tidak memiliki database atau business persistence.
15. Route target URI dan configuration diambil melalui YAML/Spring Cloud Config.
16. Tidak ada secret access langsung dari Gateway ke AWS Secrets Manager.
17. Logback JSON, MDC, metrics, dan traces berfungsi; token/secret tidak tercatat.
18. Route/security/contract/failure/E2E tests lulus.
19. Pending decisions mengenai JWT key distribution, target URI/topology, CORS origin, dan port diselesaikan sebelum runtime integration final.

# 22. Risks, Assumptions, dan Constraints

| ID | Risiko/asumsi | Dampak | Mitigasi | Status |
|---|---|---|---|---|
| GW-R01 | JWT issuer/audience/claim/key distribution belum final. | Gateway dan Auth dapat berbeda validasi; seluruh protected requests gagal atau menjadi tidak aman. | Finalisasi Auth token contract dan key distribution. | BLOCKER/PENDING |
| GW-R02 | Domain service belum tentu memvalidasi token sendiri dengan trust configuration sama. | Edge-only authentication dapat menjadi single security gate; direct internal access berisiko. | Keep services private; define downstream trust/auth pattern. | PENDING |
| GW-R03 | `/api/v1/lockers/**` dipakai Registry dan Core. | Request manual unlock/service status dapat salah route. | Specific path+method match precedes generic route. | MUST CONTROL |
| GW-R04 | `/api/v1/stations/**` dipakai Registry dan Session. | Realtime locker-state route dapat salah route. | Specific `/realtime-states` match precedes generic station route. | MUST CONTROL |
| GW-R05 | Downstream service URI/topology belum final. | Gateway tidak dapat menentukan target. | Route URI configuration melalui Spring Cloud Config; finalize runtime topology. | PENDING |
| GW-R06 | Port Gateway 8081 masih usulan. | Dashboard local base URL belum final. | Confirm port. | PENDING |
| GW-R07 | Dashboard origin dan credentials policy belum final. | CORS browser requests gagal atau terlalu permissive. | Finalize frontend origin/credentials. | PENDING |
| GW-R08 | Automatic retry bisa menggandakan physical/financial side effects. | Duplicate charge/manual unlock/provisioning. | No blind retry on mutating requests. | MUST CONTROL |
| GW-R09 | Trusted identity headers dapat spoofed oleh client. | Privilege escalation. | Strip/overwrite headers, verify JWT, downstream authorization. | MUST CONTROL |
| GW-R10 | Gateway is a single public entry point. | Gateway outage blocks dashboard API. | Define operational availability/recovery target; target PENDING. | PENDING |
| GW-R11 | Public API schema has historical field inconsistencies. | Proxy route may be correct but downstream/client contract still mismatch. | Gateway preserves provider payload and tracks schema reconciliation; no silent transformation. | PENDING |
| GW-R12 | Rate limit storage/algorithm not approved. | Abuse control not fully defined at edge. | Keep disabled until design/storage/threshold approval. | PENDING |

# 23. Pending Decisions

| ID | Decision needed | Why needed | Blocks |
|---|---|---|---|
| GW-P01 | Gateway port confirmation | `8081` is candidate, still PENDING in General PRD. | Local Dashboard connection |
| GW-P02 | Downstream URI/topology | Exact target address and protocol for each microservice. | Runtime routing |
| GW-P03 | JWT issuer/audience/claims | Exact validation policy. | Protected route authentication |
| GW-P04 | JWT verification key distribution | Static public key vs JWK/JWKS/other mechanism and rotation. | Protected route authentication |
| GW-P05 | Downstream token trust model | Whether services independently validate JWT or accept a signed/trusted propagated identity contract. | End-to-end security |
| GW-P06 | CORS allowed origin | Exact development dashboard origin. | Browser integration |
| GW-P07 | CORS credentials/cookie usage | Determines `allowCredentials` and CSRF posture. | Browser security |
| GW-P08 | X-Request-Id format/length | Safe validation and logging. | Correlation consistency |
| GW-P09 | Gateway-specific error catalog | Stable error codes and status mapping. | Error contract |
| GW-P10 | Connect/response timeout values | Per-service latency profile. | Runtime configuration |
| GW-P11 | Retry policy/route metadata | Exact safe retry scope, attempt counter, backoff. | Resilience |
| GW-P12 | Rate limiting | Redis or alternative, threshold, dimensions, 429 response. | Abuse protection |
| GW-P13 | Spring Cloud release train/dependency BOM | Compatibility with Spring Boot 4.1.1. | Build correctness |
| GW-P14 | Config Server bootstrap/import mechanism | Consistent config load and fail-fast behavior. | Runtime startup |
| GW-P15 | Public route access method/role source | Keep route-level edge auth and service-level role authorization aligned. | Authorization consistency |
| GW-P16 | Public API base URL naming | Dashboard base URL configuration key/value. | Frontend integration |

# 24. Reconciliation dan Change Impact

| Source artifact | Current issue | Required action | Affected component |
|---|---|---|---|
| General & Engineering PRD v1.1 | Gateway port 8081 masih pending. | Confirm if 8081 is adopted. | Gateway, Dashboard |
| Auth Service PRD v0.8 | RS256/JWT TTL proposals but issuer/audience/claims/key distribution pending. | Finalize token verification contract. | Auth, Gateway, downstream services |
| API Schema | Public routes are defined per domain service. | Ensure all active routes are represented without changing contract. | Gateway, Dashboard |
| API Schema | API-CORE-01/02 share `/api/v1/lockers/**` prefix with Registry endpoints. | Configure path+method precedence. | Gateway, Core, Registry |
| API Schema | API-SES-04 shares `/api/v1/stations/**` prefix with Registry endpoints. | Specific route precedence. | Gateway, Session, Registry |
| API Schema | API-CRD-03 top-up is dropped. | No gateway route. | Gateway, Card, Dashboard |
| API Schema | API-TEL-02/03 threshold APIs dropped. | No gateway route. | Gateway, Telemetry, Dashboard |
| General PRD Section 14 | Public APIs only through Gateway; services not public. | Enforce network boundary separately from route config. | Infrastructure and services |
| General PRD Section 21 | X-Request-Id generation/propagation and error conventions. | Implement global filter and response propagation. | Gateway and all downstream services |
| Infrastructure PRD | Config Server secret and client access policy pending. | Ensure Gateway only obtains its own configuration. | Infrastructure, Gateway |
| Integration Test PRD | Needs route/security/contract tests. | Include route overlap and direct internal-path blocking. | Integration Test |

# 25. Glossary

| Istilah | Definisi |
|---|---|
| API Gateway | Single public HTTP entry point for dashboard APIs. |
| Route | Predicate and target rule mapping public request to a provider service. |
| Global filter | Cross-cutting Gateway filter applied across routes. |
| Route-specific filter | Filter applied to selected downstream route. |
| Edge authentication | Verifying access credentials before forwarding request. |
| Authorization | Deciding whether the authenticated principal may perform an action/access a resource; owner is domain service. |
| Request ID | Application correlation identifier propagated via `X-Request-Id`. |
| Trace ID | Distributed tracing identifier, distinct from Request ID. |
| Downstream service | Domain service receiving proxied Gateway request. |
| CORS | Browser policy controlling cross-origin requests. |
| Trusted identity header | Header produced by verified trusted component, not arbitrary client input. |
| Pass-through | Forwarding provider response without changing its contract semantics. |

# 26. Review Notes

1. PRD ini menggunakan General & Engineering PRD v1.1, API Schema, Auth Service PRD v0.8, dan PRD provider services.
2. API Gateway menggunakan Spring Cloud Gateway dan menjadi satu public HTTP entry point.
3. Public `/api/v1/**` routes dipublikasikan sesuai route map; `/internal/v1/**` tidak dipublikasikan.
4. API-CORE-01/02 dan API-REG routes memiliki overlapping locker prefix; route precedence merupakan acceptance-critical requirement.
5. API-SES-04 memiliki station prefix yang overlap Registry; route specific harus menang.
6. Edge authentication tidak menggantikan service-level role/resource authorization.
7. Gateway tidak memiliki database, table ownership, atau migration.
8. Gateway adalah Spring Cloud Config Client dan tidak mengambil secret langsung dari AWS Secrets Manager.
9. Port 8081 masih PENDING; tidak ditetapkan final dalam PRD.
10. JWT issuer/audience/claims/key distribution, service target URI/topology, CORS origin, timeout values, retry scope, and rate limiting masih PENDING.
11. Status dokumen adalah Draft for Review sampai blocking security/routing decisions difinalisasi.

---

**Akhir dokumen — CAZKA API Gateway PRD v0.1**
