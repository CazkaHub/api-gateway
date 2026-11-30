package com.cazka.gateway.security;

import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Authenticated dashboard user principal extracted from a verified RS256 access JWT at the gateway
 * edge.
 */
@Getter
@AllArgsConstructor
public class JwtPrincipal {

    private final UUID userId;
    private final String username;
    private final String role;
}
