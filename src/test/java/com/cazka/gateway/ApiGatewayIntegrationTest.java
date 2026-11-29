package com.cazka.gateway;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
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

@SpringBootTest
@AutoConfigureMockMvc
class ApiGatewayIntegrationTest {

    private static HttpServer authStub;
    private static HttpServer registryStub;
    private static HttpServer coreStub;
    private static HttpServer sessionStub;

    @Autowired private MockMvc mockMvc;

    @BeforeAll
    static void startDownstreamStubs() throws IOException {
        authStub = createJsonStub("auth-service");
        registryStub = createJsonStub("device-registry-service");
        coreStub = createJsonStub("core-service");
        sessionStub = createSessionStub();
    }

    @AfterAll
    static void stopDownstreamStubs() {
        if (authStub != null) authStub.stop(0);
        if (registryStub != null) registryStub.stop(0);
        if (coreStub != null) coreStub.stop(0);
        if (sessionStub != null) sessionStub.stop(0);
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
    }

    @Test
    void publicAuthLoginForwardsWithoutJwtAndStripsForgedIdentityHeaders() throws Exception {
        mockMvc.perform(
                        post("/api/v1/auth/login")
                                .header("X-Request-Id", "req-gw-login")
                                .header("X-User-Id", "forged-user")
                                .header("X-User-Role", "OWNER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"username\":\"owner\",\"password\":\"secret\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "req-gw-login"))
                .andExpect(jsonPath("$.target").value("auth-service"))
                .andExpect(jsonPath("$.receivedRequestId").value("req-gw-login"))
                .andExpect(jsonPath("$.forgedUserIdPresent").value(false))
                .andExpect(jsonPath("$.forgedUserRolePresent").value(false));
    }

    @Test
    void protectedRoutesRejectMissingAndExpiredJwt() throws Exception {
        mockMvc.perform(get("/api/v1/stations"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ERR_UNAUTHORIZED"));

        String expired = TestJwtSupport.expiredToken("owner1", "OWNER");
        mockMvc.perform(get("/api/v1/stations").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ERR_TOKEN_EXPIRED"));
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

        // Conflict A: PATCH /api/v1/lockers/{id} -> device-registry-service
        mockMvc.perform(
                        patch("/api/v1/lockers/{lockerId}", lockerId)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"label\":\"L-02\"}"))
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
    void internalRoutesAndDroppedEndpointsReturn404() throws Exception {
        String token = TestJwtSupport.token("owner1", "OWNER");

        mockMvc.perform(get("/internal/v1/devices/{id}/context", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_NOT_FOUND"));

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

    private static HttpServer createJsonStub(String serviceName) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext(
                "/",
                exchange -> {
                    String reqId = exchange.getRequestHeaders().getFirst("X-Request-Id");
                    boolean hasForgedUser = exchange.getRequestHeaders().containsKey("X-User-Id");
                    boolean hasForgedRole = exchange.getRequestHeaders().containsKey("X-User-Role");
                    String json =
                            "{\"target\":\""
                                    + serviceName
                                    + "\",\"receivedRequestId\":\""
                                    + (reqId != null ? reqId : "")
                                    + "\",\"forgedUserIdPresent\":"
                                    + hasForgedUser
                                    + ",\"forgedUserRolePresent\":"
                                    + hasForgedRole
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
}
