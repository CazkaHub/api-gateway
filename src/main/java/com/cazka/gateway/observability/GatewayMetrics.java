package com.cazka.gateway.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Custom Micrometer meters tracking CAZKA API Gateway HTTP traffic, edge authentication rejections,
 * blocked internal-path probes, and downstream transport failures.
 *
 * <p>All meter tags are strictly bounded and low-cardinality (never using raw UUIDs, tokens, or
 * unbounded paths):
 *
 * <ul>
 *   <li>{@value #REQUEST_TIMER} — count and latency of incoming HTTP requests handled by the
 *       gateway (excluding {@code /actuator/**} and {@code /error}), tagged with {@code route_id},
 *       {@code downstream_service}, {@code method}, {@code status}, and {@code outcome}.
 *   <li>{@value #AUTH_REJECTED_COUNTER} — count of edge JWT authentication rejections, tagged with
 *       {@code error_code} ({@code ERR_UNAUTHORIZED}, {@code ERR_TOKEN_EXPIRED}).
 *   <li>{@value #INTERNAL_BLOCKED_COUNTER} — count of public requests blocked for targeting {@code
 *       /internal/**}, tagged with {@code method}.
 *   <li>{@value #DOWNSTREAM_ERROR_COUNTER} — count of gateway-level downstream transport errors
 *       ({@code ERR_BAD_GATEWAY}, {@code ERR_GATEWAY_TIMEOUT}, {@code ERR_INTERNAL_SERVER}), tagged
 *       with {@code route_id}, {@code downstream_service}, and {@code error_code}.
 * </ul>
 */
@Component
public class GatewayMetrics {

    public static final String METRIC_PREFIX = "cazka.gateway";
    public static final String REQUEST_TIMER = METRIC_PREFIX + ".requests";
    public static final String AUTH_REJECTED_COUNTER = METRIC_PREFIX + ".auth.rejected";
    public static final String INTERNAL_BLOCKED_COUNTER = METRIC_PREFIX + ".internal.blocked";
    public static final String DOWNSTREAM_ERROR_COUNTER = METRIC_PREFIX + ".downstream.errors";

    public static final String TAG_ROUTE_ID = "route_id";
    public static final String TAG_DOWNSTREAM_SERVICE = "downstream_service";
    public static final String TAG_METHOD = "method";
    public static final String TAG_STATUS = "status";
    public static final String TAG_OUTCOME = "outcome";
    public static final String TAG_ERROR_CODE = "error_code";

    private static final String UNKNOWN = "unknown";

    private final MeterRegistry registry;

    public GatewayMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void recordHttpRequest(
            String routeId,
            String downstreamService,
            String method,
            int status,
            String outcome,
            Duration duration) {
        Timer.builder(REQUEST_TIMER)
                .description("Incoming HTTP requests handled by the CAZKA API Gateway")
                .tag(TAG_ROUTE_ID, normalizeTag(routeId, UNKNOWN))
                .tag(TAG_DOWNSTREAM_SERVICE, normalizeTag(downstreamService, UNKNOWN))
                .tag(TAG_METHOD, normalizeTag(method, "UNKNOWN"))
                .tag(TAG_STATUS, String.valueOf(status))
                .tag(TAG_OUTCOME, normalizeTag(outcome, UNKNOWN))
                .register(registry)
                .record(duration);
    }

    public void recordAuthRejected(String errorCode) {
        Counter.builder(AUTH_REJECTED_COUNTER)
                .description("Protected requests rejected during edge JWT authentication")
                .tag(TAG_ERROR_CODE, normalizeTag(errorCode, UNKNOWN))
                .register(registry)
                .increment();
    }

    public void recordInternalPathBlocked(String method) {
        Counter.builder(INTERNAL_BLOCKED_COUNTER)
                .description("Public gateway requests blocked for targeting /internal/**")
                .tag(TAG_METHOD, normalizeTag(method, "UNKNOWN"))
                .register(registry)
                .increment();
    }

    public void recordDownstreamError(String routeId, String downstreamService, String errorCode) {
        Counter.builder(DOWNSTREAM_ERROR_COUNTER)
                .description("Downstream transport or unexpected gateway forwarding failures")
                .tag(TAG_ROUTE_ID, normalizeTag(routeId, UNKNOWN))
                .tag(TAG_DOWNSTREAM_SERVICE, normalizeTag(downstreamService, UNKNOWN))
                .tag(TAG_ERROR_CODE, normalizeTag(errorCode, UNKNOWN))
                .register(registry)
                .increment();
    }

    private static String normalizeTag(String value, String fallback) {
        return StringUtils.hasText(value) ? value : fallback;
    }
}
