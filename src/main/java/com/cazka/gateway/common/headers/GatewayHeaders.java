package com.cazka.gateway.common.headers;

import java.util.List;
import lombok.experimental.UtilityClass;

/**
 * Centralized HTTP header constants used across gateway filters, routing, and observability.
 *
 * <p>Client-supplied identity headers listed in {@link #UNTRUSTED_IDENTITY_HEADERS} are stripped
 * before forwarding to prevent privilege escalation or actor spoofing.
 */
@UtilityClass
public class GatewayHeaders {

    /** Correlation header generated or propagated across gateway and downstream services. */
    public static final String REQUEST_ID = "X-Request-Id";

    /** Reverse proxy client IP header honored only when explicitly enabled. */
    public static final String FORWARDED_FOR = "X-Forwarded-For";

    /** Client-supplied identity headers that must never be trusted from public traffic. */
    public static final List<String> UNTRUSTED_IDENTITY_HEADERS =
            List.of(
                    "X-User-Id",
                    "X-Username",
                    "X-User-Role",
                    "X-Authenticated-User",
                    "X-Authenticated-User-Id",
                    "X-Authenticated-User-Role");
}
