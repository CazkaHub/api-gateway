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
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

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
@RequiredArgsConstructor
public class EdgeJwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final RsaJwtVerifier jwtVerifier;
    private final ObjectMapper objectMapper;
    private final GatewayMetrics metrics;
    private final Clock clock;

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
                    "ERR_TOKEN_EXPIRED".equals(errorCode)
                            ? "Authentication token has expired"
                            : "Authentication token is invalid";
            logTokenRejection(errorCode);
            writeUnauthorized(response, errorCode, message);
            return;
        }

        JwtPrincipal principal = result.getPrincipal();
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + principal.getRole())));
        SecurityContextHolder.getContext().setAuthentication(auth);
        MDC.put("userId", principal.getUserId().toString());
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove("userId");
            SecurityContextHolder.clearContext();
        }
    }

    private void logTokenRejection(String errorCode) {
        metrics.recordAuthRejected(errorCode);
        MDC.put("operation", "TOKEN_VALIDATE");
        MDC.put("outcome", "REJECTED");
        MDC.put("errorCode", errorCode);
        try {
            log.warn("Edge bearer access token rejected errorCode={}", errorCode);
        } finally {
            MDC.remove("operation");
            MDC.remove("outcome");
            MDC.remove("errorCode");
        }
    }

    private void writeUnauthorized(HttpServletResponse response, String code, String message)
            throws IOException {
        SecurityContextHolder.clearContext();
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        ApiErrorResponse body = ApiErrorResponse.of(code, message, clock.instant());
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
