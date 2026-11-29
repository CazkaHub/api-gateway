package com.cazka.gateway.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "cazka")
public class GatewayProperties {

    private Security security = new Security();
    private Gateway gateway = new Gateway();

    public Security getSecurity() {
        return security;
    }

    public void setSecurity(Security security) {
        this.security = security;
    }

    public Gateway getGateway() {
        return gateway;
    }

    public void setGateway(Gateway gateway) {
        this.gateway = gateway;
    }

    public static class Security {

        private Jwt jwt = new Jwt();

        public Jwt getJwt() {
            return jwt;
        }

        public void setJwt(Jwt jwt) {
            this.jwt = jwt;
        }
    }

    public static class Jwt {

        private String publicKey;
        private String issuer = "cazka-auth-service";

        public String getPublicKey() {
            return publicKey;
        }

        public void setPublicKey(String publicKey) {
            this.publicKey = publicKey;
        }

        public String getIssuer() {
            return issuer;
        }

        public void setIssuer(String issuer) {
            this.issuer = issuer;
        }
    }

    public static class Gateway {

        private Routes routes = new Routes();
        private Http http = new Http();
        private Cors cors = new Cors();

        public Routes getRoutes() {
            return routes;
        }

        public void setRoutes(Routes routes) {
            this.routes = routes;
        }

        public Http getHttp() {
            return http;
        }

        public void setHttp(Http http) {
            this.http = http;
        }

        public Cors getCors() {
            return cors;
        }

        public void setCors(Cors cors) {
            this.cors = cors;
        }
    }

    public static class Routes {

        private String authServiceUri = "http://localhost:8083";
        private String deviceRegistryServiceUri = "http://localhost:8082";
        private String coreServiceUri = "http://localhost:8086";
        private String billingServiceUri = "http://localhost:8084";
        private String cardServiceUri = "http://localhost:8085";
        private String sessionServiceUri = "http://localhost:8087";
        private String telemetryServiceUri = "http://localhost:8088";
        private String analyticsServiceUri = "http://localhost:8089";

        public String getAuthServiceUri() {
            return authServiceUri;
        }

        public void setAuthServiceUri(String authServiceUri) {
            this.authServiceUri = authServiceUri;
        }

        public String getDeviceRegistryServiceUri() {
            return deviceRegistryServiceUri;
        }

        public void setDeviceRegistryServiceUri(String deviceRegistryServiceUri) {
            this.deviceRegistryServiceUri = deviceRegistryServiceUri;
        }

        public String getCoreServiceUri() {
            return coreServiceUri;
        }

        public void setCoreServiceUri(String coreServiceUri) {
            this.coreServiceUri = coreServiceUri;
        }

        public String getBillingServiceUri() {
            return billingServiceUri;
        }

        public void setBillingServiceUri(String billingServiceUri) {
            this.billingServiceUri = billingServiceUri;
        }

        public String getCardServiceUri() {
            return cardServiceUri;
        }

        public void setCardServiceUri(String cardServiceUri) {
            this.cardServiceUri = cardServiceUri;
        }

        public String getSessionServiceUri() {
            return sessionServiceUri;
        }

        public void setSessionServiceUri(String sessionServiceUri) {
            this.sessionServiceUri = sessionServiceUri;
        }

        public String getTelemetryServiceUri() {
            return telemetryServiceUri;
        }

        public void setTelemetryServiceUri(String telemetryServiceUri) {
            this.telemetryServiceUri = telemetryServiceUri;
        }

        public String getAnalyticsServiceUri() {
            return analyticsServiceUri;
        }

        public void setAnalyticsServiceUri(String analyticsServiceUri) {
            this.analyticsServiceUri = analyticsServiceUri;
        }
    }

    public static class Http {

        private int connectTimeoutMs = 3000;
        private int readTimeoutMs = 15000;

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }
    }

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

        public List<String> getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(List<String> allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }

        public List<String> getAllowedMethods() {
            return allowedMethods;
        }

        public void setAllowedMethods(List<String> allowedMethods) {
            this.allowedMethods = allowedMethods;
        }

        public List<String> getAllowedHeaders() {
            return allowedHeaders;
        }

        public void setAllowedHeaders(List<String> allowedHeaders) {
            this.allowedHeaders = allowedHeaders;
        }

        public List<String> getExposedHeaders() {
            return exposedHeaders;
        }

        public void setExposedHeaders(List<String> exposedHeaders) {
            this.exposedHeaders = exposedHeaders;
        }

        public boolean isAllowCredentials() {
            return allowCredentials;
        }

        public void setAllowCredentials(boolean allowCredentials) {
            this.allowCredentials = allowCredentials;
        }

        public long getMaxAgeSeconds() {
            return maxAgeSeconds;
        }

        public void setMaxAgeSeconds(long maxAgeSeconds) {
            this.maxAgeSeconds = maxAgeSeconds;
        }
    }
}
