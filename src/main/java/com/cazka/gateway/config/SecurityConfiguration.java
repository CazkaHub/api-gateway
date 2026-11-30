package com.cazka.gateway.config;

import com.cazka.gateway.common.response.ApiErrorResponse;
import com.cazka.gateway.observability.GatewayMetrics;
import com.cazka.gateway.security.EdgeJwtAuthenticationFilter;
import com.cazka.gateway.security.RsaJwtVerifier;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

/**
 * Stateless Spring Security and central CORS configuration for the CAZKA API Gateway.
 *
 * <p>Permits CORS preflight requests, public health/info probes, and unauthenticated Auth login and
 * refresh endpoints. All remaining {@code /api/v1/**} and sensitive {@code /actuator/**} endpoints
 * require a valid RS256 bearer access JWT. Fine-grained role and resource authorization remains the
 * responsibility of each owning downstream microservice.
 */
@Configuration
public class SecurityConfiguration {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            RsaJwtVerifier jwtVerifier,
            ObjectMapper objectMapper,
            GatewayMetrics metrics,
            Clock clock) {
        EdgeJwtAuthenticationFilter jwtFilter =
                new EdgeJwtAuthenticationFilter(jwtVerifier, objectMapper, metrics, clock);

        return http.csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth ->
                        auth.requestMatchers(HttpMethod.OPTIONS, "/**")
                                .permitAll()
                                .requestMatchers(
                                        "/actuator/health", "/actuator/health/**", "/actuator/info")
                                .permitAll()
                                .requestMatchers("/actuator/**")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/auth/login",
                                        "/api/v1/auth/refresh")
                                .permitAll()
                                .requestMatchers("/api/v1/**")
                                .authenticated()
                                .anyRequest()
                                .permitAll())
                .exceptionHandling(ex ->
                        ex.authenticationEntryPoint(
                                        (_, response, _) -> {
                                            metrics.recordAuthRejected("ERR_UNAUTHORIZED");
                                            response.setStatus(HttpStatus.UNAUTHORIZED.value());
                                            response.setContentType(
                                                    MediaType.APPLICATION_JSON_VALUE);
                                            response.setCharacterEncoding(
                                                    StandardCharsets.UTF_8.name());
                                            ApiErrorResponse err =
                                                    ApiErrorResponse.of(
                                                            "ERR_UNAUTHORIZED",
                                                            "Authentication is required",
                                                            clock.instant());
                                            response.getWriter()
                                                    .write(objectMapper.writeValueAsString(err));
                                        })
                                .accessDeniedHandler((_, response, _) -> {
                                    response.setStatus(HttpStatus.FORBIDDEN.value());
                                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                                    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                                    ApiErrorResponse err =
                                            ApiErrorResponse.of(
                                                    "ERR_FORBIDDEN_ROLE",
                                                    "Access denied",
                                                    clock.instant());
                                    response.getWriter()
                                            .write(objectMapper.writeValueAsString(err));
                                }))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    /** Builds the central CORS policy from {@code cazka.gateway.cors.*}. */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(GatewayProperties properties) {
        GatewayProperties.Cors corsProps = properties.getGateway().getCors();
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(corsProps.getAllowedOrigins());
        config.setAllowedMethods(corsProps.getAllowedMethods());
        config.setAllowedHeaders(corsProps.getAllowedHeaders());
        config.setExposedHeaders(corsProps.getExposedHeaders());
        config.setAllowCredentials(corsProps.isAllowCredentials());
        config.setMaxAge(corsProps.getMaxAgeSeconds());

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
