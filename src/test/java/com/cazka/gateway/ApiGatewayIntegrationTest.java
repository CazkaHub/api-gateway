package com.cazka.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cazka.gateway.observability.GatewayMetrics;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * End-to-end Spring Boot integration tests exercising routing precedence, RS256 edge JWT
 * authentication, forged identity header stripping, internal path blocking, CSV streaming, CORS,
 * downstream failure envelopes, and Actuator/Micrometer observability.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApiGatewayIntegrationTest {

    private static HttpServer authStub;
    private static HttpServer registryStub;
    private static HttpServer coreStub;
    private static HttpServer sessionStub;
    private static HttpServer billingStub;
    private static HttpServer slowAnalyticsStub;
    private static int closedCardPort;
    private static final AtomicInteger registryInternalHits = new AtomicInteger();

    @Autowired private MockMvc mockMvc;
    @Autowired private MeterRegistry meterRegistry;

    @BeforeAll
    static void startDownstreamStubs() throws IOException {
        authStub = createJsonStub("auth-service");
        registryStub = createRegistryStub();
        coreStub = createJsonStub("core-service");
        sessionStub = createSessionStub();
        billingStub = createJsonStub("billing-service");
        slowAnalyticsStub = createSlowStub();
        closedCardPort = findUnusedPort();
    }

    @AfterAll
    static void stopDownstreamStubs() {
        if (authStub != null) authStub.stop(0);
        if (registryStub != null) registryStub.stop(0);
        if (coreStub != null) coreStub.stop(0);
        if (sessionStub != null) sessionStub.stop(0);
        if (billingStub != null) billingStub.stop(0);
        if (slowAnalyticsStub != null) slowAnalyticsStub.stop(0);
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("cazka.security.jwt.public-key", TestJwtSupport::publicKeyPem);
        registry.add(
                "cazka.gateway.routes.auth-service-uri",
                () -> "http://localhost:" + authStub.getAddress().getPort());
        registry.add(
                "cazka.gateway.routes.device-registry-service-uri",
                () -> "http://localhost:" + registryStub.getAddress().getPort());
        registry.add(
                "cazka.gateway.routes.core-service-uri",
                () -> "http://localhost:" + coreStub.getAddress().getPort());
        registry.add(
                "cazka.gateway.routes.session-service-uri",
                () -> "http://localhost:" + sessionStub.getAddress().getPort());
        registry.add(
                "cazka.gateway.routes.billing-service-uri",
                () -> "http://localhost:" + billingStub.getAddress().getPort());
        registry.add(
                "cazka.gateway.routes.card-service-uri",
                () -> "http://localhost:" + closedCardPort);
        registry.add(
                "cazka.gateway.routes.analytics-service-uri",
                () -> "http://localhost:" + slowAnalyticsStub.getAddress().getPort());
    }

    @Test
    void publicAuthLoginForwardsWithoutJwtAndStripsAllForgedIdentityHeaders() throws Exception {
        mockMvc.perform(
                        post("/api/v1/auth/login")
                                .header("X-Request-Id", "req-gw-login")
                                .header("X-User-Id", "forged-user")
                                .header("X-Username", "forged-name")
                                .header("X-User-Role", "OWNER")
                                .header("X-Authenticated-User", "forged-actor")
                                .header("X-Authenticated-User-Id", UUID.randomUUID().toString())
                                .header("X-Authenticated-User-Role", "OWNER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"username\":\"owner\",\"password\":\"secret\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "req-gw-login"))
                .andExpect(jsonPath("$.target").value("auth-service"))
                .andExpect(jsonPath("$.receivedRequestId").value("req-gw-login"))
                .andExpect(jsonPath("$.forgedUserIdPresent").value(false))
                .andExpect(jsonPath("$.forgedUserRolePresent").value(false))
                .andExpect(jsonPath("$.forgedAuthenticatedUserIdPresent").value(false))
                .andExpect(jsonPath("$.forgedAuthenticatedUserRolePresent").value(false));
    }

    @Test
    void protectedRoutesRejectMissingMalformedAndExpiredJwt() throws Exception {
        mockMvc.perform(get("/api/v1/stations"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ERR_UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("Authentication is required"));

        mockMvc.perform(get("/api/v1/stations").header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ERR_UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("Authentication token is invalid"));

        String expired = TestJwtSupport.expiredToken("owner1", "OWNER");
        mockMvc.perform(get("/api/v1/stations").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ERR_TOKEN_EXPIRED"))
                .andExpect(jsonPath("$.message").value("Authentication token has expired"));

        assertThat(
                        meterRegistry
                                .get(GatewayMetrics.AUTH_REJECTED_COUNTER)
                                .tag(GatewayMetrics.TAG_ERROR_CODE, "ERR_TOKEN_EXPIRED")
                                .counter()
                                .count())
                .isGreaterThanOrEqualTo(1.0);
    }

    @Test
    void overlappingRoutesResolveToCorrectOwningServices() throws Exception {
        String token = TestJwtSupport.token("owner1", "OWNER");
        UUID lockerId = UUID.randomUUID();
        UUID stationId = UUID.randomUUID();

        // Conflict A: manual-unlock & service-status -> core-service
        mockMvc.perform(
                        post("/api/v1/lockers/{lockerId}/manual-unlock", lockerId)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"Valid manual unlock reason\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target").value("core-service"));

        mockMvc.perform(
                        patch("/api/v1/lockers/{lockerId}/service-status", lockerId)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"OUT_OF_SERVICE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target").value("core-service"));

        // Conflict A: PATCH /api/v1/lockers/{id} & devices-history -> device-registry-service
        mockMvc.perform(
                        patch("/api/v1/lockers/{lockerId}", lockerId)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"label\":\"L-02\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target").value("device-registry-service"));

        mockMvc.perform(
                        get("/api/v1/lockers/{lockerId}/devices-history", lockerId)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target").value("device-registry-service"));

        mockMvc.perform(
                        get("/api/v1/device-registry/audit-logs")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target").value("device-registry-service"));

        // Conflict B: GET /api/v1/stations/{id}/realtime-states -> session-service
        mockMvc.perform(
                        get("/api/v1/stations/{stationId}/realtime-states", stationId)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target").value("session-service"));

        // Conflict B: GET /api/v1/stations/{id}/lockers -> device-registry-service
        mockMvc.perform(
                        get("/api/v1/stations/{stationId}/lockers", stationId)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target").value("device-registry-service"));

        // Additional service routing check: billing-service
        mockMvc.perform(get("/api/v1/tariffs/active").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target").value("billing-service"));
    }

    @Test
    void csvExportPreservesHeadersAndCorsPreflightWorksWithoutJwt() throws Exception {
        String token = TestJwtSupport.token("owner1", "OWNER");

        mockMvc.perform(
                        get("/api/v1/sessions/export-csv")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv; charset=utf-8"))
                .andExpect(
                        header().string(
                                        "Content-Disposition",
                                        "attachment; filename=\"sessions.csv\""))
                .andExpect(content().string("session_id,total_cost_rp\ns1,5000\n"));

        mockMvc.perform(
                        options("/api/v1/stations")
                                .header("Origin", "http://localhost:3000")
                                .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));
    }

    @Test
    void internalRoutesAndDroppedEndpointsAreNeverExposedAndReturn404() throws Exception {
        String token = TestJwtSupport.token("owner1", "OWNER");
        int hitsBefore = registryInternalHits.get();

        // Unauthenticated internal path probe
        mockMvc.perform(get("/internal/v1/devices/{id}/context", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.code").value("ERR_NOT_FOUND"));

        // Authenticated internal path probe (must still be blocked with 404, never forwarded)
        mockMvc.perform(
                        get("/internal/v1/devices/{id}/context", UUID.randomUUID())
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_NOT_FOUND"));

        mockMvc.perform(
                        patch("/internal/v1/lockers/{id}/service-status", UUID.randomUUID())
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"OUT_OF_SERVICE\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_NOT_FOUND"));

        // Case-variation bypass probe
        mockMvc.perform(
                        get("/INTERNAL/v1/lockers/{id}/context", UUID.randomUUID())
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_NOT_FOUND"));

        assertThat(registryInternalHits.get()).isEqualTo(hitsBefore);
        assertThat(
                        meterRegistry
                                .get(GatewayMetrics.INTERNAL_BLOCKED_COUNTER)
                                .tag(GatewayMetrics.TAG_METHOD, "GET")
                                .counter()
                                .count())
                .isGreaterThanOrEqualTo(3.0);

        // Dropped endpoints return 404
        mockMvc.perform(
                        get("/api/v1/telemetry/thresholds")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_NOT_FOUND"));

        mockMvc.perform(
                        post("/api/v1/cards/{id}/topup", UUID.randomUUID())
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_NOT_FOUND"));
    }

    @Test
    void downstreamFailureAndTimeoutReturnSafeGatewayErrorEnvelopes() throws Exception {
        String token = TestJwtSupport.token("owner1", "OWNER");

        // Unreachable downstream -> 502 ERR_BAD_GATEWAY
        mockMvc.perform(get("/api/v1/cards").header("Authorization", "Bearer " + token))
                .andExpect(status().isBadGateway())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.code").value("ERR_BAD_GATEWAY"))
                .andExpect(
                        jsonPath("$.message")
                                .value("Downstream service is temporarily unreachable"));

        // Slow downstream exceeding read-timeout-ms -> 504 ERR_GATEWAY_TIMEOUT
        mockMvc.perform(
                        get("/api/v1/analytics/realtime-overview")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isGatewayTimeout())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.code").value("ERR_GATEWAY_TIMEOUT"))
                .andExpect(
                        jsonPath("$.message").value("Downstream service did not respond in time"));
    }

    @Test
    void actuatorHealthAndInfoArePublicWhileMetricsRequireJwt() throws Exception {
        String token = TestJwtSupport.token("owner1", "OWNER");

        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/info")).andExpect(status().isOk());

        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ERR_UNAUTHORIZED"));

        // Trigger one gateway request so cazka.gateway.requests is registered
        mockMvc.perform(get("/api/v1/stations").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(
                        get("/actuator/metrics/" + GatewayMetrics.REQUEST_TIMER)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(GatewayMetrics.REQUEST_TIMER));
    }

    private static HttpServer createJsonStub(String serviceName) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext(
                "/",
                exchange -> {
                    String reqId = exchange.getRequestHeaders().getFirst("X-Request-Id");
                    boolean hasForgedUser = exchange.getRequestHeaders().containsKey("X-User-Id");
                    boolean hasForgedRole = exchange.getRequestHeaders().containsKey("X-User-Role");
                    boolean hasForgedAuthUserId =
                            exchange.getRequestHeaders().containsKey("X-Authenticated-User-Id");
                    boolean hasForgedAuthUserRole =
                            exchange.getRequestHeaders().containsKey("X-Authenticated-User-Role");
                    String json =
                            "{\"target\":\""
                                    + serviceName
                                    + "\",\"receivedRequestId\":\""
                                    + (reqId != null ? reqId : "")
                                    + "\",\"forgedUserIdPresent\":"
                                    + hasForgedUser
                                    + ",\"forgedUserRolePresent\":"
                                    + hasForgedRole
                                    + ",\"forgedAuthenticatedUserIdPresent\":"
                                    + hasForgedAuthUserId
                                    + ",\"forgedAuthenticatedUserRolePresent\":"
                                    + hasForgedAuthUserRole
                                    + "}";
                    byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                });
        server.start();
        return server;
    }

    private static HttpServer createRegistryStub() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext(
                "/internal/",
                exchange -> {
                    registryInternalHits.incrementAndGet();
                    byte[] bytes = "{\"leaked\":true}".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                });
        server.createContext(
                "/",
                exchange -> {
                    byte[] bytes =
                            "{\"target\":\"device-registry-service\"}"
                                    .getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                });
        server.start();
        return server;
    }

    private static HttpServer createSessionStub() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext(
                "/api/v1/sessions/export-csv",
                exchange -> {
                    byte[] bytes =
                            "session_id,total_cost_rp\ns1,5000\n".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "text/csv; charset=utf-8");
                    exchange.getResponseHeaders()
                            .set("Content-Disposition", "attachment; filename=\"sessions.csv\"");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                });
        server.createContext(
                "/",
                exchange -> {
                    byte[] bytes =
                            "{\"target\":\"session-service\"}".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                });
        server.start();
        return server;
    }

    private static HttpServer createSlowStub() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext(
                "/",
                exchange -> {
                    try {
                        Thread.sleep(3000L);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                    byte[] bytes =
                            "{\"target\":\"analytics-service\"}".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                });
        server.start();
        return server;
    }

    private static int findUnusedPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
