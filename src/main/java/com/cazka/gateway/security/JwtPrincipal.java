package com.cazka.gateway.security;

import java.util.UUID;
import lombok.Value;

/**
 * Authenticated dashboard user principal extracted from a verified RS256 access JWT at the gateway
 * edge.
 */
@Value
public class JwtPrincipal {

    UUID userId;
    String username;
    String role;
}
