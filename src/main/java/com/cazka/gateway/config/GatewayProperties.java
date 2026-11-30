package com.cazka.gateway.config;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Externalized configuration properties for the CAZKA API Gateway bound under the {@code cazka}
 * prefix.
 *
 * <p>Values are resolved from Spring Cloud Config Server ({@code api-gateway.yml} and shared {@code
 * jwt} / {@code observability} profiles) with local development defaults.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "cazka")
public class GatewayProperties {

    private Security security = new Security();
    private Gateway gateway = new Gateway();

    /** Security-related gateway properties. */
    @Getter
    @Setter
    public static class Security {

        private Jwt jwt = new Jwt();
    }

    /** RS256 JWT edge verification settings. */
    @Getter
    @Setter
    public static class Jwt {

        /** PEM-encoded X.509 RSA public key used to verify access token signatures. */
        private String publicKey;

        /** Expected {@code iss} claim matching Auth Service tokens. */
        private String issuer = "cazka-auth-service";
    }

    /** Core API Gateway routing, HTTP client, CORS, and edge proxy properties. */
    @Getter
    @Setter
    public static class Gateway {

        private Routes routes = new Routes();
        private Http http = new Http();
        private Cors cors = new Cors();

        /**
         * Whether to trust {@code X-Forwarded-For} when resolving client IP addresses for access
         * logs. Enable only when deployed behind a trusted reverse proxy or load balancer.
         */
        private boolean trustForwardedHeaders = false;
    }

    /** Target base URIs for each downstream CAZKA microservice. */
    @Getter
    @Setter
    public static class Routes {

        private String authServiceUri = "http://localhost:8083";
        private String deviceRegistryServiceUri = "http://localhost:8082";
        private String coreServiceUri = "http://localhost:8086";
        private String billingServiceUri = "http://localhost:8084";
        private String cardServiceUri = "http://localhost:8085";
        private String sessionServiceUri = "http://localhost:8087";
        private String telemetryServiceUri = "http://localhost:8088";
        private String analyticsServiceUri = "http://localhost:8089";
    }

    /** Downstream HTTP connection and read timeout settings in milliseconds. */
    @Getter
    @Setter
    public static class Http {

        private int connectTimeoutMs = 3000;
        private int readTimeoutMs = 15000;
    }

    /** Central browser CORS policy applied at the API Gateway edge. */
    @Getter
    @Setter
    public static class Cors {

        private List<String> allowedOrigins = new ArrayList<>(List.of("http://localhost:3000"));
        private List<String> allowedMethods =
                new ArrayList<>(List.of("GET", "POST", "PATCH", "OPTIONS"));
        private List<String> allowedHeaders =
                new ArrayList<>(List.of("Authorization", "Content-Type", "X-Request-Id", "Accept"));
        private List<String> exposedHeaders =
                new ArrayList<>(List.of("X-Request-Id", "Content-Disposition"));
        private boolean allowCredentials = false;
        private long maxAgeSeconds = 3600L;
    }
}
