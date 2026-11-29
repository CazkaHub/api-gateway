package com.cazka.gateway.common.error;

import com.cazka.gateway.common.response.ApiErrorResponse;
import java.net.SocketTimeoutException;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GatewayExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayExceptionHandler.class);

    private final Clock clock;

    public GatewayExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(
                        ApiErrorResponse.of(
                                "ERR_NOT_FOUND",
                                "Endpoint atau resource tidak ditemukan",
                                clock.instant()));
    }

    @ExceptionHandler(ResourceAccessException.class)
    public ResponseEntity<ApiErrorResponse> handleDownstreamAccessFailure(
            ResourceAccessException ex) {
        Throwable cause = ex.getMostSpecificCause();
        if (cause instanceof SocketTimeoutException) {
            log.warn("Downstream gateway timeout");
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                    .body(
                            ApiErrorResponse.of(
                                    "ERR_GATEWAY_TIMEOUT",
                                    "Layanan tujuan tidak merespons tepat waktu",
                                    clock.instant()));
        }
        log.warn("Downstream service unreachable");
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(
                        ApiErrorResponse.of(
                                "ERR_BAD_GATEWAY",
                                "Layanan tujuan sementara tidak dapat dijangkau",
                                clock.instant()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception ex) {
        log.error("Unhandled gateway exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(
                        ApiErrorResponse.of(
                                "ERR_INTERNAL_SERVER",
                                "Terjadi kesalahan internal pada API Gateway",
                                clock.instant()));
    }
}
