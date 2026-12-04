package com.cazka.gateway.common.error;

import lombok.experimental.UtilityClass;

/**
 * Centralized CAZKA public gateway error codes emitted by edge filters, security handlers, and
 * centralized exception handling.
 */
@UtilityClass
public class GatewayErrorCodes {

    public static final String UNAUTHORIZED = "ERR_UNAUTHORIZED";
    public static final String TOKEN_EXPIRED = "ERR_TOKEN_EXPIRED";
    public static final String FORBIDDEN_ROLE = "ERR_FORBIDDEN_ROLE";
    public static final String NOT_FOUND = "ERR_NOT_FOUND";
    public static final String BAD_GATEWAY = "ERR_BAD_GATEWAY";
    public static final String GATEWAY_TIMEOUT = "ERR_GATEWAY_TIMEOUT";
    public static final String INTERNAL_SERVER = "ERR_INTERNAL_SERVER";
}
