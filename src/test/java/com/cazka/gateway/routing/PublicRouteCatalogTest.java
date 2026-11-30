package com.cazka.gateway.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.cazka.gateway.config.GatewayProperties;
import com.cazka.gateway.routing.PublicRouteCatalog.EndpointSpec;
import com.cazka.gateway.routing.PublicRouteCatalog.RouteGroup;
import com.cazka.gateway.routing.PublicRouteCatalog.RouteMatch;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Unit tests verifying public route allowlisting, precedence resolution, and internal isolation.
 */
class PublicRouteCatalogTest {

    private final PublicRouteCatalog catalog = new PublicRouteCatalog(new GatewayProperties());

    @Test
    void allRegisteredRoutesAreStrictlyPublicApiV1Paths() {
        assertThat(catalog.getRouteGroups()).isNotEmpty();
        for (RouteGroup group : catalog.getRouteGroups()) {
            assertThat(group.getEndpoints()).isNotEmpty();
            for (EndpointSpec endpoint : group.getEndpoints()) {
                assertThat(endpoint.getPathPattern()).startsWith("/api/v1/");
                assertThat(endpoint.getPathPattern().toLowerCase()).doesNotContain("/internal/");
            }
        }
    }

    @Test
    void resolvesOverlappingLockerAndStationRoutesByStrictPrecedence() {
        String id = UUID.randomUUID().toString();

        // Conflict A: core-service locker operations precede device-registry-service
        RouteMatch unlock = catalog.resolve("POST", "/api/v1/lockers/" + id + "/manual-unlock");
        assertThat(unlock.getDownstreamService()).isEqualTo("core-service");
        assertThat(unlock.getOperation()).isEqualTo("API-CORE-01");
        assertThat(unlock.getPathTemplate()).isEqualTo("/api/v1/lockers/{lockerId}/manual-unlock");

        RouteMatch status = catalog.resolve("PATCH", "/api/v1/lockers/" + id + "/service-status");
        assertThat(status.getDownstreamService()).isEqualTo("core-service");
        assertThat(status.getOperation()).isEqualTo("API-CORE-02");

        RouteMatch updateLocker = catalog.resolve("PATCH", "/api/v1/lockers/" + id);
        assertThat(updateLocker.getDownstreamService()).isEqualTo("device-registry-service");
        assertThat(updateLocker.getOperation()).isEqualTo("API-REG-08");

        RouteMatch deviceHistory =
                catalog.resolve("GET", "/api/v1/lockers/" + id + "/devices-history");
        assertThat(deviceHistory.getDownstreamService()).isEqualTo("device-registry-service");

        // Conflict B: session-service realtime states precede device-registry-service stations
        RouteMatch realtime = catalog.resolve("GET", "/api/v1/stations/" + id + "/realtime-states");
        assertThat(realtime.getDownstreamService()).isEqualTo("session-service");
        assertThat(realtime.getOperation()).isEqualTo("API-SES-04");

        RouteMatch stationLockers = catalog.resolve("GET", "/api/v1/stations/" + id + "/lockers");
        assertThat(stationLockers.getDownstreamService()).isEqualTo("device-registry-service");
        assertThat(stationLockers.getOperation()).isEqualTo("API-REG-04");
    }

    @Test
    void sessionExportCsvMatchesBeforeGenericSessionIdTemplate() {
        RouteMatch csv = catalog.resolve("GET", "/api/v1/sessions/export-csv");
        assertThat(csv.getDownstreamService()).isEqualTo("session-service");
        assertThat(csv.getOperation()).isEqualTo("API-SES-02");
        assertThat(csv.getPathTemplate()).isEqualTo("/api/v1/sessions/export-csv");

        RouteMatch detail = catalog.resolve("GET", "/api/v1/sessions/" + UUID.randomUUID());
        assertThat(detail.getOperation()).isEqualTo("API-SES-03");
        assertThat(detail.getPathTemplate()).isEqualTo("/api/v1/sessions/{sessionId}");
    }

    @Test
    void classifiesInternalAndDroppedEndpointsSafely() {
        assertThat(catalog.resolve("GET", "/internal/v1/devices/123/context").getRouteId())
                .isEqualTo(PublicRouteCatalog.ROUTE_ID_BLOCKED_INTERNAL);
        assertThat(
                        catalog.resolve("PATCH", "//INTERNAL/v1/lockers/123/service-status")
                                .getRouteId())
                .isEqualTo(PublicRouteCatalog.ROUTE_ID_BLOCKED_INTERNAL);

        assertThat(catalog.resolve("GET", "/api/v1/telemetry/thresholds").getRouteId())
                .isEqualTo(PublicRouteCatalog.ROUTE_ID_UNMATCHED);
        assertThat(catalog.resolve("POST", "/api/v1/cards/123/topup").getRouteId())
                .isEqualTo(PublicRouteCatalog.ROUTE_ID_UNMATCHED);
    }
}
