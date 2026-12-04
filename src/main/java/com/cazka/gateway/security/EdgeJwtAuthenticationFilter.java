package com.cazka.gateway.security;

import com.cazka.gateway.common.error.GatewayErrorCodes;
import com.cazka.gateway.common.error.GatewayErrorResponseWriter;
import com.cazka.gateway.observability.GatewayMetrics;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Edge RS256 JWT authentication filter executed within the Spring Security filter chain.
 *
 * <p>Validates incoming {@code Authorization: Bearer <token>} headers on protected routes,
 * populates the Spring {@link org.springframework.security.core.context.SecurityContext} and
 * Logback MDC ({@code userId}), and forwards the original {@code Authorization} header downstream
 * so each owning microservice can enforce fine-grained role and resource authorization.
 *
 * <p>Tokens and {@code Authorization} header values are never written to logs or error responses.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EdgeJwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final RsaJwtVerifier jwtVerifier;
    private final GatewayMetrics metrics;
    private final GatewayErrorResponseWriter errorResponseWriter;

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        String uri = request.getRequestURI();
        if (uri == null) {
            return true;
        }
        if (uri.equals("/actuator/health")
                || uri.startsWith("/actuator/health/")
                || uri.equals("/actuator/info")) {
            return true;
        }
        if (HttpMethod.POST.matches(request.getMethod())
                && ("/api/v1/auth/login".equals(uri) || "/api/v1/auth/refresh".equals(uri))) {
            return true;
        }
        return !uri.startsWith("/api/v1/") && !uri.startsWith("/actuator/");
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(BEARER_PREFIX.length()).trim();
        RsaJwtVerifier.VerificationResult result = jwtVerifier.verify(token);
        if (!result.isValid()) {
            String errorCode = result.getErrorCode();
            String message =
                    GatewayErrorCodes.TOKEN_EXPIRED.equals(errorCode)
                            ? "Authentication token has expired"
                            : "Authentication token is invalid";
            logTokenRejection(errorCode);
            SecurityContextHolder.clearContext();
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED, errorCode, message);
            return;
        }

        JwtPrincipal principal = result.getPrincipal();
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + principal.getRole())));
        SecurityContextHolder.getContext().setAuthentication(auth);
        try (var _ = MDC.putCloseable("userId", principal.getUserId().toString())) {
            filterChain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void logTokenRejection(String errorCode) {
        metrics.recordAuthRejected(errorCode);
        try (var _ = MDC.putCloseable("operation", "TOKEN_VALIDATE");
                var _ = MDC.putCloseable("outcome", "REJECTED");
                var _ = MDC.putCloseable("errorCode", errorCode)) {
            log.warn("Edge bearer access token rejected errorCode={}", errorCode);
        }
    }
}
