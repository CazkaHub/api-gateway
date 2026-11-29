package com.cazka.gateway.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
public class RequestIdFilterConfiguration {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    @Bean
    public FilterRegistrationBean<OncePerRequestFilter> requestIdFilterRegistration() {
        FilterRegistrationBean<OncePerRequestFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new RequestIdCorrelationFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    static class RequestIdCorrelationFilter extends OncePerRequestFilter {

        @Override
        protected void doFilterInternal(
                @NonNull HttpServletRequest request,
                @NonNull HttpServletResponse response,
                @NonNull FilterChain filterChain)
                throws ServletException, IOException {
            String raw = request.getHeader(REQUEST_ID_HEADER);
            String requestId = sanitizeOrGenerate(raw);
            MDC.put("requestId", requestId);
            response.setHeader(REQUEST_ID_HEADER, requestId);

            HttpServletRequest wrapped =
                    new HttpServletRequestWrapper(request) {
                        @Override
                        public String getHeader(String name) {
                            if (REQUEST_ID_HEADER.equalsIgnoreCase(name)) {
                                return requestId;
                            }
                            return super.getHeader(name);
                        }

                        @Override
                        public Enumeration<String> getHeaders(String name) {
                            if (REQUEST_ID_HEADER.equalsIgnoreCase(name)) {
                                return Collections.enumeration(List.of(requestId));
                            }
                            return super.getHeaders(name);
                        }
                    };

            try {
                filterChain.doFilter(wrapped, response);
            } finally {
                MDC.remove("requestId");
            }
        }

        private String sanitizeOrGenerate(String raw) {
            if (raw == null || raw.isBlank()) {
                return UUID.randomUUID().toString();
            }
            String trimmed = raw.trim();
            if (trimmed.length() > 128 || !trimmed.matches("^[a-zA-Z0-9._:-]+$")) {
                return UUID.randomUUID().toString();
            }
            return trimmed;
        }
    }
}
