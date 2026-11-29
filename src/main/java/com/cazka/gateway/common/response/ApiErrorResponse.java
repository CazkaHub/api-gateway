package com.cazka.gateway.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiErrorResponse {

    private final boolean success;
    private final String code;
    private final String message;
    private final List<Object> errors;
    private final Instant timestamp;

    public ApiErrorResponse(
            boolean success, String code, String message, List<Object> errors, Instant timestamp) {
        this.success = success;
        this.code = code;
        this.message = message;
        this.errors = errors;
        this.timestamp = timestamp;
    }

    public static ApiErrorResponse of(String code, String message, Instant timestamp) {
        return new ApiErrorResponse(false, code, message, null, timestamp);
    }

    public boolean isSuccess() {
        return success;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public List<Object> getErrors() {
        return errors;
    }

    public Instant getTimestamp() {
        return timestamp;
    }
}
