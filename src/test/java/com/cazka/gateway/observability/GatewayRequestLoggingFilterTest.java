package com.cazka.gateway.observability;

import static org.assertj.core.api.Assertions.assertThat;

import com.cazka.gateway.common.headers.GatewayHeaders;
import com.cazka.gateway.config.GatewayProperties;
import com.cazka.gateway.routing.PublicRouteCatalog;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Unit tests for {@link GatewayRequestLoggingFilter} correlation, MDC lifecycle, and metrics. */
class GatewayRequestLoggingFilterTest {

    private SimpleMeterRegistry meterRegistry;
    private GatewayRequestLoggingFilter filter;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        GatewayProperties properties = new GatewayProperties();
        PublicRouteCatalog catalog = new PublicRouteCatalog(properties);
        GatewayMetrics metrics = new GatewayMetrics(meterRegistry);
        filter = new GatewayRequestLoggingFilter(metrics, properties, catalog);
    }

    @Test
    void excludesActuatorAndErrorEndpointsFromAccessLogsAndMetrics() {
        MockHttpServletRequest actuatorReq = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletRequest errorReq = new MockHttpServletRequest("GET", "/error");
        MockHttpServletRequest apiReq = new MockHttpServletRequest("GET", "/api/v1/stations");
        MockHttpServletRequest internalReq =
                new MockHttpServletRequest("GET", "/internal/v1/devices/1/context");

        assertThat(filter.shouldNotFilter(actuatorReq)).isTrue();
        assertThat(filter.shouldNotFilter(errorReq)).isTrue();
        assertThat(filter.shouldNotFilter(apiReq)).isFalse();
        assertThat(filter.shouldNotFilter(internalReq)).isFalse();
    }

    @Test
    void sanitizesUnsafeRequestIdsAndPreservesValidOnes() {
        assertThat(GatewayRequestLoggingFilter.sanitizeOrGenerate("req-123:abc_45.6"))
                .isEqualTo("req-123:abc_45.6");

        String generatedFromBlank = GatewayRequestLoggingFilter.sanitizeOrGenerate("   ");
        assertThat(generatedFromBlank).isNotBlank();

        String generatedFromUnsafe =
                GatewayRequestLoggingFilter.sanitizeOrGenerate("bad\r\nheader-injection");
        assertThat(generatedFromUnsafe).isNotEqualTo("bad\r\nheader-injection");
    }

    @Test
    void propagatesRequestIdPopulatesAndClearsMdcAndRecordsLowCardinalityMetrics()
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/stations");
        request.addHeader(GatewayHeaders.REQUEST_ID, "req-obs-001");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<String> observedMdcRequestId = new AtomicReference<>();
        AtomicReference<String> observedRouteId = new AtomicReference<>();
        FilterChain chain =
                (req, res) -> {
                    observedMdcRequestId.set(MDC.get("requestId"));
                    observedRouteId.set(MDC.get("routeId"));
                    ((MockHttpServletResponse) res).setStatus(200);
                };

        filter.doFilter(request, response, chain);

        assertThat(observedMdcRequestId.get()).isEqualTo("req-obs-001");
        assertThat(observedRouteId.get()).isEqualTo("registry-routes");
        assertThat(response.getHeader(GatewayHeaders.REQUEST_ID)).isEqualTo("req-obs-001");
        assertThat(MDC.get("requestId")).isNull();
        assertThat(MDC.get("routeId")).isNull();

        assertThat(
                        meterRegistry
                                .get(GatewayMetrics.REQUEST_TIMER)
                                .tag(GatewayMetrics.TAG_ROUTE_ID, "registry-routes")
                                .tag(
                                        GatewayMetrics.TAG_DOWNSTREAM_SERVICE,
                                        "device-registry-service")
                                .tag(GatewayMetrics.TAG_METHOD, "GET")
                                .tag(GatewayMetrics.TAG_STATUS, "200")
                                .tag(GatewayMetrics.TAG_OUTCOME, "success")
                                .timer()
                                .count())
                .isEqualTo(1L);
    }
}
