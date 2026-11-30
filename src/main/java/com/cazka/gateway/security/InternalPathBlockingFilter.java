package com.cazka.gateway.security;

import com.cazka.gateway.common.response.ApiErrorResponse;
import com.cazka.gateway.observability.GatewayMetrics;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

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

    private final ObjectMapper objectMapper;
    private final GatewayMetrics metrics;
    private final Clock clock;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        if (isInternalPath(request.getRequestURI()) || isInternalPath(request.getServletPath())) {
            String method = request.getMethod();
            metrics.recordInternalPathBlocked(method);
            MDC.put("operation", "INTERNAL_PATH_BLOCK");
            MDC.put("outcome", "BLOCKED");
            MDC.put("errorCode", "ERR_NOT_FOUND");
            try {
                log.warn(
                        "Blocked public gateway request to internal path method={} path={}",
                        method,
                        request.getRequestURI());
            } finally {
                MDC.remove("operation");
                MDC.remove("outcome");
                MDC.remove("errorCode");
            }

            response.setStatus(HttpStatus.NOT_FOUND.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            ApiErrorResponse body =
                    ApiErrorResponse.of(
                            "ERR_NOT_FOUND", "Endpoint or resource not found", clock.instant());
            response.getWriter().write(objectMapper.writeValueAsString(body));
            return;
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Checks whether the given raw request path resolves to the {@code /internal} namespace after
     * normalizing repeated slashes and case.
     */
    static boolean isInternalPath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return false;
        }
        String normalized = rawPath.trim().replaceAll("/+", "/").toLowerCase(Locale.ROOT);
        return "/internal".equals(normalized) || normalized.startsWith("/internal/");
    }
}
