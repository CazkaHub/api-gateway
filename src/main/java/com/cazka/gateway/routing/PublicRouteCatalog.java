package com.cazka.gateway.routing;

import com.cazka.gateway.config.GatewayProperties;
import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Getter;
import lombok.Value;
import org.springframework.beans.factory.annotation.Autowired;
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
    private static final Pattern MULTIPLE_SLASHES = Pattern.compile("/+");

    @Getter private final List<RouteGroup> routeGroups;
    private final List<CompiledEndpoint> compiledEndpoints;

    @Autowired
    public PublicRouteCatalog(GatewayProperties properties) {
        List<RouteGroup> groups = buildRouteGroups(properties.getGateway().getRoutes());
        validateCatalog(groups);
        this.routeGroups = groups;
        this.compiledEndpoints = compileEndpoints(groups);
    }

    /**
     * Resolves an incoming HTTP method and raw request path to a bounded, low-cardinality {@link
     * RouteMatch} suitable for structured MDC logs and Micrometer metric tags.
     */
    public RouteMatch resolve(String method, String path) {
        if (path == null || path.isBlank()) {
            return RouteMatch.unmatched();
        }
        String normalizedPath = normalizePath(path);
        if (isNormalizedInternalPath(normalizedPath)) {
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

    /**
     * Checks whether the given raw request path resolves to the {@code /internal} namespace after
     * normalizing repeated slashes and case.
     */
    public static boolean isInternalPath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return false;
        }
        return isNormalizedInternalPath(normalizePath(rawPath));
    }

    private static String normalizePath(String rawPath) {
        return MULTIPLE_SLASHES.matcher(rawPath.trim()).replaceAll("/");
    }

    private static boolean isNormalizedInternalPath(String normalizedPath) {
        String lowerPath = normalizedPath.toLowerCase(Locale.ROOT);
        return "/internal".equals(lowerPath) || lowerPath.startsWith("/internal/");
    }

    private static List<RouteGroup> buildRouteGroups(GatewayProperties.Routes routes) {
        return List.of(
                routeGroup(
                        "auth-routes",
                        "auth-service",
                        routes.getAuthServiceUri(),
                        endpoint("API-AUTH-01", HttpMethod.POST, "/api/v1/auth/login"),
                        endpoint("API-AUTH-02", HttpMethod.POST, "/api/v1/auth/refresh"),
                        endpoint("API-AUTH-03", HttpMethod.POST, "/api/v1/auth/logout"),
                        endpoint("API-AUTH-04", HttpMethod.GET, "/api/v1/auth/me")),
                // Conflict A: Core locker operations MUST precede Registry /api/v1/lockers/**
                routeGroup(
                        "core-locker-routes",
                        "core-service",
                        routes.getCoreServiceUri(),
                        endpoint(
                                "API-CORE-01",
                                HttpMethod.POST,
                                "/api/v1/lockers/{lockerId}/manual-unlock"),
                        endpoint(
                                "API-CORE-02",
                                HttpMethod.PATCH,
                                "/api/v1/lockers/{lockerId}/service-status")),
                // Conflict B: Session realtime states MUST precede Registry /api/v1/stations/**
                routeGroup(
                        "session-realtime-states-route",
                        "session-service",
                        routes.getSessionServiceUri(),
                        endpoint(
                                "API-SES-04",
                                HttpMethod.GET,
                                "/api/v1/stations/{stationId}/realtime-states")),
                // Device Registry routes
                routeGroup(
                        "registry-routes",
                        "device-registry-service",
                        routes.getDeviceRegistryServiceUri(),
                        endpoint("API-REG-01", HttpMethod.GET, "/api/v1/stations"),
                        endpoint("API-REG-02", HttpMethod.POST, "/api/v1/stations"),
                        endpoint("API-REG-03", HttpMethod.PATCH, "/api/v1/stations/{stationId}"),
                        endpoint(
                                "API-REG-04",
                                HttpMethod.GET,
                                "/api/v1/stations/{stationId}/lockers"),
                        endpoint(
                                "API-REG-05",
                                HttpMethod.POST,
                                "/api/v1/stations/{stationId}/lockers"),
                        endpoint(
                                "API-REG-06",
                                HttpMethod.POST,
                                "/api/v1/lockers/{lockerId}/replace-device"),
                        endpoint(
                                "API-REG-07", HttpMethod.POST, "/api/v1/devices/{deviceId}/revoke"),
                        endpoint("API-REG-08", HttpMethod.PATCH, "/api/v1/lockers/{lockerId}"),
                        endpoint(
                                "API-REG-HISTORY",
                                HttpMethod.GET,
                                "/api/v1/lockers/{lockerId}/devices-history"),
                        endpoint("API-REG-09", HttpMethod.GET, "/api/v1/registry/audit-logs"),
                        endpoint(
                                "API-REG-09-ALIAS",
                                HttpMethod.GET,
                                "/api/v1/device-registry/audit-logs")),
                // Billing routes
                routeGroup(
                        "billing-routes",
                        "billing-service",
                        routes.getBillingServiceUri(),
                        endpoint("API-BIL-01", HttpMethod.GET, "/api/v1/tariffs/active"),
                        endpoint("API-BIL-02", HttpMethod.GET, "/api/v1/tariffs/history"),
                        endpoint("API-BIL-03", HttpMethod.POST, "/api/v1/tariffs")),
                // Card routes (dropped API-CRD-03 /topup intentionally omitted)
                routeGroup(
                        "card-routes",
                        "card-service",
                        routes.getCardServiceUri(),
                        endpoint("API-CRD-01", HttpMethod.GET, "/api/v1/cards"),
                        endpoint("API-CRD-02", HttpMethod.POST, "/api/v1/cards"),
                        endpoint(
                                "API-CRD-STATUS",
                                HttpMethod.PATCH,
                                "/api/v1/cards/{cardId}/status")),
                // Session routes (export-csv MUST precede {sessionId} for exact template matching)
                routeGroup(
                        "session-routes",
                        "session-service",
                        routes.getSessionServiceUri(),
                        endpoint("API-SES-01", HttpMethod.GET, "/api/v1/sessions"),
                        endpoint("API-SES-02", HttpMethod.GET, "/api/v1/sessions/export-csv"),
                        endpoint("API-SES-03", HttpMethod.GET, "/api/v1/sessions/{sessionId}")),
                // Telemetry routes (dropped API-TEL-02/03 /thresholds intentionally omitted)
                routeGroup(
                        "telemetry-routes",
                        "telemetry-service",
                        routes.getTelemetryServiceUri(),
                        endpoint(
                                "API-TEL-01",
                                HttpMethod.GET,
                                "/api/v1/telemetry/sessions/{sessionId}/power-curve")),
                // Analytics routes
                routeGroup(
                        "analytics-routes",
                        "analytics-service",
                        routes.getAnalyticsServiceUri(),
                        endpoint(
                                "API-ANL-01",
                                HttpMethod.GET,
                                "/api/v1/analytics/realtime-overview"),
                        endpoint("API-ANL-02", HttpMethod.GET, "/api/v1/analytics/period-summary"),
                        endpoint("API-ANL-03", HttpMethod.GET, "/api/v1/analytics/trends"),
                        endpoint("API-ANL-04", HttpMethod.GET, "/api/v1/analytics/utilization")));
    }

    private static RouteGroup routeGroup(
            String routeId, String downstreamService, String targetUri, EndpointSpec... endpoints) {
        return new RouteGroup(
                routeId, downstreamService, URI.create(targetUri), List.of(endpoints));
    }

    private static EndpointSpec endpoint(String apiId, HttpMethod method, String pathPattern) {
        return new EndpointSpec(apiId, method, pathPattern);
    }

    private static List<CompiledEndpoint> compileEndpoints(List<RouteGroup> groups) {
        return groups.stream()
                .flatMap(group ->
                        group.getEndpoints().stream()
                                .map(endpoint ->
                                        new CompiledEndpoint(
                                                group.getRouteId(),
                                                group.getDownstreamService(),
                                                endpoint.getApiId(),
                                                endpoint.getMethod(),
                                                endpoint.getPathPattern(),
                                                PATTERN_PARSER.parse(endpoint.getPathPattern()))))
                .toList();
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
    @Value
    public static class RouteGroup {

        String routeId;
        String downstreamService;
        URI targetUri;
        List<EndpointSpec> endpoints;
    }

    /** Single explicitly allowlisted public API endpoint. */
    @Value
    public static class EndpointSpec {

        String apiId;
        HttpMethod method;
        String pathPattern;
    }

    /** Low-cardinality route resolution metadata for observability. */
    @Value
    public static class RouteMatch {

        String routeId;
        String downstreamService;
        String operation;
        String pathTemplate;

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

    @Value
    private static class CompiledEndpoint {

        String routeId;
        String downstreamService;
        String apiId;
        HttpMethod method;
        String pathPattern;
        PathPattern compiledPattern;
    }
}
