package com.cazka.gateway.routing;

import com.cazka.gateway.config.GatewayProperties;
import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Authoritative, ordered catalog of all active public CAZKA API routes exposed by the API Gateway.
 *
 * <p>The gateway exposes clean, resource-oriented {@code /api/v1/...} endpoints without leaking
 * internal microservice names in URL prefixes (e.g., no {@code /auth/api/v1/...} rewrite). Every
 * active public endpoint is explicitly allowlisted with its HTTP method and path pattern in strict
 * precedence order so overlapping prefixes resolve deterministically:
 *
 * <ul>
 *   <li><strong>Conflict A ({@code /api/v1/lockers/**}):</strong> {@code core-service} locker
 *       operations ({@code /manual-unlock}, {@code /service-status}) are registered before {@code
 *       device-registry-service} locker routes.
 *   <li><strong>Conflict B ({@code /api/v1/stations/**}):</strong> {@code session-service} realtime
 *       station states ({@code /realtime-states}) are registered before {@code
 *       device-registry-service} station routes.
 * </ul>
 *
 * <p>Internal endpoints under {@code /internal/**} and dropped endpoints ({@code API-CRD-03},
 * {@code API-TEL-02/03}) are never registered. Startup invariants fail fast if any route violates
 * public-only rules or duplicates a route ID.
 */
@Component
public class PublicRouteCatalog {

    public static final String ROUTE_ID_BLOCKED_INTERNAL = "blocked-internal";
    public static final String ROUTE_ID_UNMATCHED = "unmatched";
    public static final String SERVICE_NONE = "none";

    private static final PathPatternParser PATTERN_PARSER = new PathPatternParser();

    @Getter private final List<RouteGroup> routeGroups;
    private final List<CompiledEndpoint> compiledEndpoints;

    public PublicRouteCatalog(GatewayProperties properties) {
        GatewayProperties.Routes routes = properties.getGateway().getRoutes();

        List<RouteGroup> groups =
                List.of(
                        new RouteGroup(
                                "auth-routes",
                                "auth-service",
                                URI.create(routes.getAuthServiceUri()),
                                List.of(
                                        new EndpointSpec(
                                                "API-AUTH-01",
                                                HttpMethod.POST,
                                                "/api/v1/auth/login"),
                                        new EndpointSpec(
                                                "API-AUTH-02",
                                                HttpMethod.POST,
                                                "/api/v1/auth/refresh"),
                                        new EndpointSpec(
                                                "API-AUTH-03",
                                                HttpMethod.POST,
                                                "/api/v1/auth/logout"),
                                        new EndpointSpec(
                                                "API-AUTH-04", HttpMethod.GET, "/api/v1/auth/me"),
                                        new EndpointSpec(
                                                "API-AUTH-05",
                                                HttpMethod.PATCH,
                                                "/api/v1/auth/me"),
                                        new EndpointSpec(
                                                "API-AUTH-06",
                                                HttpMethod.PATCH,
                                                "/api/v1/auth/me/password"),
                                        new EndpointSpec(
                                                "API-AUTH-07",
                                                HttpMethod.GET,
                                                "/api/v1/auth/users"),
                                        new EndpointSpec(
                                                "API-AUTH-08",
                                                HttpMethod.POST,
                                                "/api/v1/auth/users"),
                                        new EndpointSpec(
                                                "API-AUTH-09",
                                                HttpMethod.PATCH,
                                                "/api/v1/auth/users/{userId}"),
                                        new EndpointSpec(
                                                "API-AUTH-10",
                                                HttpMethod.DELETE,
                                                "/api/v1/auth/users/{userId}"))),
                        // Conflict A: Core locker operations MUST precede Registry
                        // /api/v1/lockers/**
                        new RouteGroup(
                                "core-locker-routes",
                                "core-service",
                                URI.create(routes.getCoreServiceUri()),
                                List.of(
                                        new EndpointSpec(
                                                "API-CORE-01",
                                                HttpMethod.POST,
                                                "/api/v1/lockers/{lockerId}/manual-unlock"),
                                        new EndpointSpec(
                                                "API-CORE-02",
                                                HttpMethod.PATCH,
                                                "/api/v1/lockers/{lockerId}/service-status"))),
                        // Conflict B: Session realtime states MUST precede Registry
                        // /api/v1/stations/**
                        new RouteGroup(
                                "session-realtime-states-route",
                                "session-service",
                                URI.create(routes.getSessionServiceUri()),
                                List.of(
                                        new EndpointSpec(
                                                "API-SES-04",
                                                HttpMethod.GET,
                                                "/api/v1/stations/{stationId}/realtime-states"))),
                        // Device Registry routes
                        new RouteGroup(
                                "registry-routes",
                                "device-registry-service",
                                URI.create(routes.getDeviceRegistryServiceUri()),
                                List.of(
                                        new EndpointSpec(
                                                "API-REG-01", HttpMethod.GET, "/api/v1/stations"),
                                        new EndpointSpec(
                                                "API-REG-02", HttpMethod.POST, "/api/v1/stations"),
                                        new EndpointSpec(
                                                "API-REG-03",
                                                HttpMethod.PATCH,
                                                "/api/v1/stations/{stationId}"),
                                        new EndpointSpec(
                                                "API-REG-04",
                                                HttpMethod.GET,
                                                "/api/v1/stations/{stationId}/lockers"),
                                        new EndpointSpec(
                                                "API-REG-05",
                                                HttpMethod.POST,
                                                "/api/v1/stations/{stationId}/lockers"),
                                        new EndpointSpec(
                                                "API-REG-06",
                                                HttpMethod.POST,
                                                "/api/v1/lockers/{lockerId}/replace-device"),
                                        new EndpointSpec(
                                                "API-REG-07",
                                                HttpMethod.POST,
                                                "/api/v1/devices/{deviceId}/revoke"),
                                        new EndpointSpec(
                                                "API-REG-08",
                                                HttpMethod.PATCH,
                                                "/api/v1/lockers/{lockerId}"),
                                        new EndpointSpec(
                                                "API-REG-HISTORY",
                                                HttpMethod.GET,
                                                "/api/v1/lockers/{lockerId}/devices-history"),
                                        new EndpointSpec(
                                                "API-REG-09",
                                                HttpMethod.GET,
                                                "/api/v1/registry/audit-logs"),
                                        new EndpointSpec(
                                                "API-REG-09-ALIAS",
                                                HttpMethod.GET,
                                                "/api/v1/device-registry/audit-logs"))),
                        // Billing routes
                        new RouteGroup(
                                "billing-routes",
                                "billing-service",
                                URI.create(routes.getBillingServiceUri()),
                                List.of(
                                        new EndpointSpec(
                                                "API-BIL-01",
                                                HttpMethod.GET,
                                                "/api/v1/tariffs/active"),
                                        new EndpointSpec(
                                                "API-BIL-02",
                                                HttpMethod.GET,
                                                "/api/v1/tariffs/history"),
                                        new EndpointSpec(
                                                "API-BIL-03", HttpMethod.POST, "/api/v1/tariffs"))),
                        // Card routes (dropped API-CRD-03 /topup intentionally omitted)
                        new RouteGroup(
                                "card-routes",
                                "card-service",
                                URI.create(routes.getCardServiceUri()),
                                List.of(
                                        new EndpointSpec(
                                                "API-CRD-01", HttpMethod.GET, "/api/v1/cards"),
                                        new EndpointSpec(
                                                "API-CRD-02", HttpMethod.POST, "/api/v1/cards"),
                                        new EndpointSpec(
                                                "API-CRD-STATUS",
                                                HttpMethod.PATCH,
                                                "/api/v1/cards/{cardId}/status"))),
                        // Session routes (export-csv MUST precede {sessionId} for exact template
                        // matching)
                        new RouteGroup(
                                "session-routes",
                                "session-service",
                                URI.create(routes.getSessionServiceUri()),
                                List.of(
                                        new EndpointSpec(
                                                "API-SES-01", HttpMethod.GET, "/api/v1/sessions"),
                                        new EndpointSpec(
                                                "API-SES-02",
                                                HttpMethod.GET,
                                                "/api/v1/sessions/export-csv"),
                                        new EndpointSpec(
                                                "API-SES-03",
                                                HttpMethod.GET,
                                                "/api/v1/sessions/{sessionId}"))),
                        // Telemetry routes (dropped API-TEL-02/03 /thresholds intentionally
                        // omitted)
                        new RouteGroup(
                                "telemetry-routes",
                                "telemetry-service",
                                URI.create(routes.getTelemetryServiceUri()),
                                List.of(
                                        new EndpointSpec(
                                                "API-TEL-01",
                                                HttpMethod.GET,
                                                "/api/v1/telemetry/sessions/{sessionId}/power-curve"))),
                        // Analytics routes
                        new RouteGroup(
                                "analytics-routes",
                                "analytics-service",
                                URI.create(routes.getAnalyticsServiceUri()),
                                List.of(
                                        new EndpointSpec(
                                                "API-ANL-01",
                                                HttpMethod.GET,
                                                "/api/v1/analytics/realtime-overview"),
                                        new EndpointSpec(
                                                "API-ANL-02",
                                                HttpMethod.GET,
                                                "/api/v1/analytics/period-summary"),
                                        new EndpointSpec(
                                                "API-ANL-03",
                                                HttpMethod.GET,
                                                "/api/v1/analytics/trends"),
                                        new EndpointSpec(
                                                "API-ANL-04",
                                                HttpMethod.GET,
                                                "/api/v1/analytics/utilization"))));

        validateCatalog(groups);
        this.routeGroups = groups;
        this.compiledEndpoints =
                groups.stream()
                        .flatMap(group ->
                                group.getEndpoints().stream()
                                        .map(endpoint ->
                                                new CompiledEndpoint(
                                                        group.getRouteId(),
                                                        group.getDownstreamService(),
                                                        endpoint.getApiId(),
                                                        endpoint.getMethod(),
                                                        endpoint.getPathPattern(),
                                                        PATTERN_PARSER.parse(
                                                                endpoint.getPathPattern()))))
                        .toList();
    }

    /**
     * Resolves an incoming HTTP method and raw request path to a bounded, low-cardinality {@link
     * RouteMatch} suitable for structured MDC logs and Micrometer metric tags.
     */
    public RouteMatch resolve(String method, String path) {
        if (path == null || path.isBlank()) {
            return RouteMatch.unmatched();
        }
        String normalizedPath = path.trim().replaceAll("/+", "/");
        String lowerPath = normalizedPath.toLowerCase(Locale.ROOT);
        if ("/internal".equals(lowerPath) || lowerPath.startsWith("/internal/")) {
            return RouteMatch.blockedInternal();
        }

        HttpMethod httpMethod = method != null ? HttpMethod.valueOf(method) : null;
        PathContainer pathContainer = PathContainer.parsePath(normalizedPath);
        for (CompiledEndpoint candidate : compiledEndpoints) {
            if (candidate.getMethod().equals(httpMethod)
                    && candidate.getCompiledPattern().matches(pathContainer)) {
                return new RouteMatch(
                        candidate.getRouteId(),
                        candidate.getDownstreamService(),
                        candidate.getApiId(),
                        candidate.getPathPattern());
            }
        }
        return RouteMatch.unmatched();
    }

    private static void validateCatalog(List<RouteGroup> groups) {
        Set<String> seenRouteIds = new HashSet<>();
        for (RouteGroup group : groups) {
            if (group.getRouteId() == null || group.getRouteId().isBlank()) {
                throw new IllegalStateException("Gateway routeId must not be blank");
            }
            if (!seenRouteIds.add(group.getRouteId())) {
                throw new IllegalStateException("Duplicate gateway routeId: " + group.getRouteId());
            }
            if (group.getTargetUri() == null || group.getTargetUri().getScheme() == null) {
                throw new IllegalStateException(
                        "Invalid target URI configured for routeId: " + group.getRouteId());
            }
            for (EndpointSpec endpoint : group.getEndpoints()) {
                String pattern = endpoint.getPathPattern();
                if (pattern == null || !pattern.startsWith("/api/v1/")) {
                    throw new IllegalStateException(
                            "Public gateway routes must start with /api/v1/ (found: "
                                    + pattern
                                    + ")");
                }
                if (pattern.toLowerCase(Locale.ROOT).startsWith("/internal/")) {
                    throw new IllegalStateException(
                            "Internal paths must never be exposed by the API Gateway: " + pattern);
                }
            }
        }
    }

    /** Logical group of public endpoints forwarded to a single downstream microservice. */
    @Getter
    @AllArgsConstructor
    public static class RouteGroup {

        private final String routeId;
        private final String downstreamService;
        private final URI targetUri;
        private final List<EndpointSpec> endpoints;
    }

    /** Single explicitly allowlisted public API endpoint. */
    @Getter
    @AllArgsConstructor
    public static class EndpointSpec {

        private final String apiId;
        private final HttpMethod method;
        private final String pathPattern;
    }

    /** Low-cardinality route resolution metadata for observability. */
    @Getter
    @AllArgsConstructor
    public static class RouteMatch {

        private final String routeId;
        private final String downstreamService;
        private final String operation;
        private final String pathTemplate;

        public static RouteMatch blockedInternal() {
            return new RouteMatch(
                    ROUTE_ID_BLOCKED_INTERNAL,
                    SERVICE_NONE,
                    "gateway.internal_blocked",
                    "/internal/**");
        }

        public static RouteMatch unmatched() {
            return new RouteMatch(
                    ROUTE_ID_UNMATCHED, SERVICE_NONE, "gateway.unmatched", "unmatched");
        }
    }

    @Getter
    @AllArgsConstructor
    private static class CompiledEndpoint {

        private final String routeId;
        private final String downstreamService;
        private final String apiId;
        private final HttpMethod method;
        private final String pathPattern;
        private final PathPattern compiledPattern;
    }
}
