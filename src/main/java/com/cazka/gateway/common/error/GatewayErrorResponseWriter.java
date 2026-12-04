package com.cazka.gateway.common.error;

import com.cazka.gateway.common.response.ApiErrorResponse;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Writes standardized UTF-8 JSON {@link ApiErrorResponse} envelopes directly to servlet responses
 * for edge filters and Spring Security exception handlers.
 */
@Component
@RequiredArgsConstructor
public class GatewayErrorResponseWriter {

    private final ObjectMapper objectMapper;
    private final Clock clock;

    public void write(
            HttpServletResponse response, HttpStatus status, String errorCode, String message)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        ApiErrorResponse body = ApiErrorResponse.of(errorCode, message, clock.instant());
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
