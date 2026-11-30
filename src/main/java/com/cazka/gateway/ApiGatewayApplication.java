package com.cazka.gateway;

import com.cazka.gateway.config.GatewayProperties;
import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Entry point for the CAZKA Public HTTP API Gateway.
 *
 * <p>Serves as the single public HTTP edge proxy for {@code cazka-dashboard}, handling public route
 * dispatch, edge RS256 JWT authentication, internal path isolation, CORS, request correlation, and
 * observability without maintaining any database or business state.
 */
@SpringBootApplication
@EnableConfigurationProperties(GatewayProperties.class)
public class ApiGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(ApiGatewayApplication.class, args);
    }

    /** Provides a UTC system {@link Clock} for deterministic timestamps and JWT expiry checks. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
