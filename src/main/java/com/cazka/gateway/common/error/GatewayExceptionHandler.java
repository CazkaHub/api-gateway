package com.cazka.gateway.common.error;

import com.cazka.gateway.common.response.ApiErrorResponse;
import com.cazka.gateway.observability.GatewayMetrics;
import com.cazka.gateway.routing.PublicRouteCatalog;
import com.cazka.gateway.routing.PublicRouteCatalog.RouteMatch;
import jakarta.servlet.http.HttpServletRequest;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Centralized exception handler translating gateway-side failures into client-safe CAZKA {@link
 * ApiErrorResponse} envelopes without exposing internal hostnames, upstream URIs, or stack traces.
 *
 * <p>Downstream domain errors returned by owning microservices are relayed unchanged by Spring
 * Cloud Gateway and are not intercepted here.
 */
@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class GatewayExceptionHandler {

    private final Clock clock;
    private final GatewayMetrics metrics;
    private final PublicRouteCatalog routeCatalog;

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(
                        ApiErrorResponse.of(
                                "ERR_NOT_FOUND",
                                "Endpoint or resource not found",
                                clock.instant()));
    }

    @ExceptionHandler(ResourceAccessException.class)
    public ResponseEntity<ApiErrorResponse> handleDownstreamAccessFailure(
            ResourceAccessException ex, HttpServletRequest request) {
        RouteMatch match = routeCatalog.resolve(request.getMethod(), request.getRequestURI());
        if (isTimeoutFailure(ex)) {
            recordFailure(match, "ERR_GATEWAY_TIMEOUT", "Downstream gateway timeout", null);
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                    .body(
                            ApiErrorResponse.of(
                                    "ERR_GATEWAY_TIMEOUT",
                                    "Downstream service did not respond in time",
                                    clock.instant()));
        }
        recordFailure(match, "ERR_BAD_GATEWAY", "Downstream service unreachable", null);
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(
                        ApiErrorResponse.of(
                                "ERR_BAD_GATEWAY",
                                "Downstream service is temporarily unreachable",
                                clock.instant()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(
            Exception ex, HttpServletRequest request) {
        RouteMatch match = routeCatalog.resolve(request.getMethod(), request.getRequestURI());
        recordFailure(match, "ERR_INTERNAL_SERVER", "Unhandled gateway exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(
                        ApiErrorResponse.of(
                                "ERR_INTERNAL_SERVER",
                                "An internal error occurred in the API Gateway",
                                clock.instant()));
    }

    private void recordFailure(
            RouteMatch match, String errorCode, String logMessage, Throwable ex) {
        metrics.recordDownstreamError(match.getRouteId(), match.getDownstreamService(), errorCode);
        MDC.put("errorCode", errorCode);
        try {
            if (ex != null) {
                log.error(
                        "{} routeId={} downstreamService={} errorCode={}",
                        logMessage,
                        match.getRouteId(),
                        match.getDownstreamService(),
                        errorCode,
                        ex);
            } else {
                log.warn(
                        "{} routeId={} downstreamService={} errorCode={}",
                        logMessage,
                        match.getRouteId(),
                        match.getDownstreamService(),
                        errorCode);
            }
        } finally {
            MDC.remove("errorCode");
        }
    }

    private static boolean isTimeoutFailure(ResourceAccessException ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof SocketTimeoutException
                    || cursor instanceof HttpTimeoutException) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }
}
