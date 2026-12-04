package com.cazka.gateway.security;

import com.cazka.gateway.common.error.GatewayErrorCodes;
import com.cazka.gateway.common.error.GatewayErrorResponseWriter;
import com.cazka.gateway.observability.GatewayMetrics;
import com.cazka.gateway.routing.PublicRouteCatalog;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Explicit defense-in-depth edge guard that blocks all requests targeting internal
 * service-to-service paths ({@code /internal/**}, including {@code /internal/v1/**}).
 *
 * <p>Runs immediately after {@link com.cazka.gateway.observability.GatewayRequestLoggingFilter} and
 * before Spring Security so every attempt to hit an internal path—whether authenticated or
 * unauthenticated, regardless of HTTP method, casing, or duplicate slashes—returns a uniform {@code
 * 404 ERR_NOT_FOUND} without ever reaching downstream routes or leaking whether an internal
 * endpoint exists.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
@RequiredArgsConstructor
public class InternalPathBlockingFilter extends OncePerRequestFilter {

    private final GatewayMetrics metrics;
    private final GatewayErrorResponseWriter errorResponseWriter;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        if (isInternalPath(request.getRequestURI()) || isInternalPath(request.getServletPath())) {
            String method = request.getMethod();
            metrics.recordInternalPathBlocked(method);
            try (var _ = MDC.putCloseable("operation", "INTERNAL_PATH_BLOCK");
                    var _ = MDC.putCloseable("outcome", "BLOCKED");
                    var _ = MDC.putCloseable("errorCode", GatewayErrorCodes.NOT_FOUND)) {
                log.warn(
                        "Blocked public gateway request to internal path method={} path={}",
                        method,
                        request.getRequestURI());
            }

            errorResponseWriter.write(
                    response,
                    HttpStatus.NOT_FOUND,
                    GatewayErrorCodes.NOT_FOUND,
                    "Endpoint or resource not found");
            return;
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Checks whether the given raw request path resolves to the {@code /internal} namespace after
     * normalizing repeated slashes and case.
     */
    static boolean isInternalPath(String rawPath) {
        return PublicRouteCatalog.isInternalPath(rawPath);
    }
}
