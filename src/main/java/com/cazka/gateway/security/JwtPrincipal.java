package com.cazka.gateway.security;

import java.util.UUID;

public class JwtPrincipal {

    private final UUID userId;
    private final String username;
    private final String role;

    public JwtPrincipal(UUID userId, String username, String role) {
        this.userId = userId;
        this.username = username;
        this.role = role;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public String getRole() {
        return role;
    }
}
