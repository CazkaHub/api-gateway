package com.cazka.gateway.observability;

import com.cazka.gateway.common.headers.GatewayHeaders;
import com.cazka.gateway.config.GatewayProperties;
import com.cazka.gateway.routing.PublicRouteCatalog;
import com.cazka.gateway.routing.PublicRouteCatalog.RouteMatch;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Propagates {@code X-Request-Id}, logs every incoming API Gateway HTTP request with structured MDC
 * correlation fields, and records low-cardinality Micrometer metrics via {@link GatewayMetrics}.
 *
 * <p>Runs at {@link Ordered#HIGHEST_PRECEDENCE} + 10—after Spring's observation filter populates
 * OpenTelemetry {@code traceId}/{@code spanId} and before internal-path blocking and Spring
 * Security—matching the CAZKA {@code auth-service} and {@code infrastructure} observability
 * standard.
 *
 * <p>Actuator endpoints ({@code /actuator/**}) and {@code /error} are excluded so container health
 * probes do not pollute access logs or gateway request metrics. {@code Authorization} headers,
 * bearer tokens, cookies, and request/response bodies are never logged.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
public class GatewayRequestLoggingFilter extends OncePerRequestFilter {

    private static final int MAX_REQUEST_ID_LENGTH = 128;
    private static final Pattern SAFE_REQUEST_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9._:-]+$");
    private static final String ACCESS_LOG_FORMAT =
            "Gateway request completed method={} routeId={} downstreamService={} pathTemplate={}"
                    + " clientIp={} status={} outcome={} durationMs={}";
    private static final List<String> MANAGED_MDC_KEYS =
            List.of(
                    "requestId",
                    "operation",
                    "routeId",
                    "downstreamService",
                    "clientIp",
                    "httpMethod",
                    "httpPath",
                    "httpStatus",
                    "durationMs",
                    "outcome");

    private final GatewayMetrics metrics;
    private final GatewayProperties gatewayProperties;
    private final PublicRouteCatalog routeCatalog;

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        String path = request.getRequestURI();
        return path != null && (path.startsWith("/actuator") || path.equals("/error"));
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        long startNanos = System.nanoTime();
        String requestId = sanitizeOrGenerate(request.getHeader(GatewayHeaders.REQUEST_ID));
        String clientIp = resolveClientIp(request);
        String method = request.getMethod();
        String path = request.getRequestURI();
        RouteMatch routeMatch = routeCatalog.resolve(method, path);

        populateRequestMdc(requestId, routeMatch, clientIp, method);
        response.setHeader(GatewayHeaders.REQUEST_ID, requestId);

        HttpServletRequest wrappedRequest = wrapWithRequestId(request, requestId);

        Throwable failure = null;
        try {
            filterChain.doFilter(wrappedRequest, response);
        } catch (Throwable ex) {
            failure = ex;
            throw ex;
        } finally {
            Duration duration = Duration.ofNanos(System.nanoTime() - startNanos);
            int status =
                    failure != null
                            ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR
                            : response.getStatus();
            String outcome = classifyOutcome(status, failure);

            MDC.put("operation", routeMatch.getOperation());
            MDC.put("httpStatus", String.valueOf(status));
            MDC.put("durationMs", String.valueOf(duration.toMillis()));
            MDC.put("outcome", outcome);

            metrics.recordHttpRequest(
                    routeMatch.getRouteId(),
                    routeMatch.getDownstreamService(),
                    method,
                    status,
                    outcome,
                    duration);
            logAccess(method, routeMatch, clientIp, status, outcome, duration, failure);

            MANAGED_MDC_KEYS.forEach(MDC::remove);
        }
    }

    /**
     * Validates an incoming {@code X-Request-Id} header or generates a random UUID when absent,
     * oversized, or containing unsafe characters.
     */
    static String sanitizeOrGenerate(String raw) {
        if (raw == null || raw.isBlank()) {
            return UUID.randomUUID().toString();
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_REQUEST_ID_LENGTH
                || !SAFE_REQUEST_ID_PATTERN.matcher(trimmed).matches()) {
            return UUID.randomUUID().toString();
        }
        return trimmed;
    }

    private static void populateRequestMdc(
            String requestId, RouteMatch routeMatch, String clientIp, String method) {
        MDC.put("requestId", requestId);
        MDC.put("operation", routeMatch.getOperation());
        MDC.put("routeId", routeMatch.getRouteId());
        MDC.put("downstreamService", routeMatch.getDownstreamService());
        MDC.put("clientIp", clientIp);
        MDC.put("httpMethod", method);
        MDC.put("httpPath", routeMatch.getPathTemplate());
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (gatewayProperties.getGateway().isTrustForwardedHeaders()) {
            String forwarded = request.getHeader(GatewayHeaders.FORWARDED_FOR);
            if (StringUtils.hasText(forwarded)) {
                int comma = forwarded.indexOf(',');
                return (comma >= 0 ? forwarded.substring(0, comma) : forwarded).strip();
            }
        }
        return request.getRemoteAddr();
    }

    private static HttpServletRequest wrapWithRequestId(
            HttpServletRequest request, String requestId) {
        return new HttpServletRequestWrapper(request) {
            @Override
            public String getHeader(String name) {
                if (GatewayHeaders.REQUEST_ID.equalsIgnoreCase(name)) {
                    return requestId;
                }
                return super.getHeader(name);
            }

            @Override
            public Enumeration<String> getHeaders(String name) {
                if (GatewayHeaders.REQUEST_ID.equalsIgnoreCase(name)) {
                    return Collections.enumeration(List.of(requestId));
                }
                return super.getHeaders(name);
            }
        };
    }

    private static void logAccess(
            String method,
            RouteMatch routeMatch,
            String clientIp,
            int status,
            String outcome,
            Duration duration,
            Throwable failure) {
        if (failure != null || status >= 500) {
            log.error(
                    ACCESS_LOG_FORMAT,
                    method,
                    routeMatch.getRouteId(),
                    routeMatch.getDownstreamService(),
                    routeMatch.getPathTemplate(),
                    clientIp,
                    status,
                    outcome,
                    duration.toMillis(),
                    failure);
        } else if (status >= 400) {
            log.warn(
                    ACCESS_LOG_FORMAT,
                    method,
                    routeMatch.getRouteId(),
                    routeMatch.getDownstreamService(),
                    routeMatch.getPathTemplate(),
                    clientIp,
                    status,
                    outcome,
                    duration.toMillis());
        } else {
            log.info(
                    ACCESS_LOG_FORMAT,
                    method,
                    routeMatch.getRouteId(),
                    routeMatch.getDownstreamService(),
                    routeMatch.getPathTemplate(),
                    clientIp,
                    status,
                    outcome,
                    duration.toMillis());
        }
    }

    private static String classifyOutcome(int status, Throwable failure) {
        if (failure != null || status >= 500) {
            return "server_error";
        }
        if (status >= 400) {
            return "client_error";
        }
        return "success";
    }
}
