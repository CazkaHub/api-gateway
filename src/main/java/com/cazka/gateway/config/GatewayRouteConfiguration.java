package com.cazka.gateway.config;

import static org.springframework.cloud.gateway.server.mvc.filter.AfterFilterFunctions.removeResponseHeader;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.removeRequestHeader;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.web.servlet.function.RequestPredicates.GET;
import static org.springframework.web.servlet.function.RequestPredicates.PATCH;
import static org.springframework.web.servlet.function.RequestPredicates.POST;

import java.net.URI;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RequestPredicate;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

@Configuration
public class GatewayRouteConfiguration {

    @Bean
    public RouterFunction<ServerResponse> cazkaPublicRoutes(GatewayProperties properties) {
        GatewayProperties.Routes r = properties.getGateway().getRoutes();

        URI authUri = URI.create(r.getAuthServiceUri());
        URI registryUri = URI.create(r.getDeviceRegistryServiceUri());
        URI coreUri = URI.create(r.getCoreServiceUri());
        URI billingUri = URI.create(r.getBillingServiceUri());
        URI cardUri = URI.create(r.getCardServiceUri());
        URI sessionUri = URI.create(r.getSessionServiceUri());
        URI telemetryUri = URI.create(r.getTelemetryServiceUri());
        URI analyticsUri = URI.create(r.getAnalyticsServiceUri());

        return buildRoute(
                        "auth-routes",
                        POST("/api/v1/auth/login")
                                .or(POST("/api/v1/auth/refresh"))
                                .or(POST("/api/v1/auth/logout"))
                                .or(GET("/api/v1/auth/me")),
                        authUri)
                // Conflict A: Core locker operations MUST precede Registry /api/v1/lockers/**
                .and(
                        buildRoute(
                                "core-locker-routes",
                                POST("/api/v1/lockers/{lockerId}/manual-unlock")
                                        .or(PATCH("/api/v1/lockers/{lockerId}/service-status")),
                                coreUri))
                // Conflict B: Session realtime states MUST precede Registry /api/v1/stations/**
                .and(
                        buildRoute(
                                "session-realtime-states-route",
                                GET("/api/v1/stations/{stationId}/realtime-states"),
                                sessionUri))
                // Device Registry routes
                .and(
                        buildRoute(
                                "registry-routes",
                                GET("/api/v1/stations")
                                        .or(POST("/api/v1/stations"))
                                        .or(PATCH("/api/v1/stations/{stationId}"))
                                        .or(GET("/api/v1/stations/{stationId}/lockers"))
                                        .or(POST("/api/v1/stations/{stationId}/lockers"))
                                        .or(POST("/api/v1/lockers/{lockerId}/replace-device"))
                                        .or(PATCH("/api/v1/lockers/{lockerId}"))
                                        .or(POST("/api/v1/devices/{deviceId}/revoke"))
                                        .or(GET("/api/v1/registry/audit-logs")),
                                registryUri))
                // Billing routes
                .and(
                        buildRoute(
                                "billing-routes",
                                GET("/api/v1/tariffs/active")
                                        .or(GET("/api/v1/tariffs/history"))
                                        .or(POST("/api/v1/tariffs")),
                                billingUri))
                // Card routes (API-CRD-03 /topup intentionally omitted)
                .and(
                        buildRoute(
                                "card-routes",
                                GET("/api/v1/cards")
                                        .or(POST("/api/v1/cards"))
                                        .or(PATCH("/api/v1/cards/{cardId}/status")),
                                cardUri))
                // Session routes (includes CSV export API-SES-02)
                .and(
                        buildRoute(
                                "session-routes",
                                GET("/api/v1/sessions")
                                        .or(GET("/api/v1/sessions/export-csv"))
                                        .or(GET("/api/v1/sessions/{sessionId}")),
                                sessionUri))
                // Telemetry routes (API-TEL-02/03 /thresholds intentionally omitted)
                .and(
                        buildRoute(
                                "telemetry-routes",
                                GET("/api/v1/telemetry/sessions/{sessionId}/power-curve"),
                                telemetryUri))
                // Analytics routes
                .and(
                        buildRoute(
                                "analytics-routes",
                                GET("/api/v1/analytics/realtime-overview")
                                        .or(GET("/api/v1/analytics/period-summary"))
                                        .or(GET("/api/v1/analytics/trends"))
                                        .or(GET("/api/v1/analytics/utilization")),
                                analyticsUri));
    }

    private RouterFunction<ServerResponse> buildRoute(
            String routeId, RequestPredicate predicate, URI targetUri) {
        return route(routeId)
                .route(predicate, http())
                .before(uri(targetUri))
                .before(removeRequestHeader("X-User-Id"))
                .before(removeRequestHeader("X-Username"))
                .before(removeRequestHeader("X-User-Role"))
                .before(removeRequestHeader("X-Authenticated-User"))
                .after(removeResponseHeader("X-Request-Id"))
                .build();
    }
}
