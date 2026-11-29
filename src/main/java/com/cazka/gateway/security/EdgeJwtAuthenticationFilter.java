package com.cazka.gateway.security;

import com.cazka.gateway.common.response.ApiErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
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

public class EdgeJwtAuthenticationFilter extends OncePerRequestFilter {

    private final RsaJwtVerifier jwtVerifier;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public EdgeJwtAuthenticationFilter(
            RsaJwtVerifier jwtVerifier, ObjectMapper objectMapper, Clock clock) {
        this.jwtVerifier = jwtVerifier;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        String uri = request.getRequestURI();
        if (uri == null || !uri.startsWith("/api/v1/")) {
            return true;
        }
        return "/api/v1/auth/login".equals(uri) || "/api/v1/auth/refresh".equals(uri);
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            writeUnauthorized(response, "ERR_UNAUTHORIZED", "Token autentikasi tidak ditemukan");
            return;
        }
        String token = header.substring(7).trim();
        RsaJwtVerifier.VerificationResult result = jwtVerifier.verify(token);
        if (!result.isValid()) {
            String message =
                    "ERR_TOKEN_EXPIRED".equals(result.getErrorCode())
                            ? "Token autentikasi telah kedaluwarsa"
                            : "Token autentikasi tidak valid";
            writeUnauthorized(response, result.getErrorCode(), message);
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

    private void writeUnauthorized(HttpServletResponse response, String code, String message)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        ApiErrorResponse body = ApiErrorResponse.of(code, message, clock.instant());
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
