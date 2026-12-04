package com.cazka.gateway.config;

import com.cazka.gateway.common.error.GatewayErrorCodes;
import com.cazka.gateway.common.error.GatewayErrorResponseWriter;
import com.cazka.gateway.observability.GatewayMetrics;
import com.cazka.gateway.security.EdgeJwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Stateless Spring Security and central CORS configuration for the CAZKA API Gateway.
 *
 * <p>Permits CORS preflight requests, public health/info probes, and unauthenticated Auth login and
 * refresh endpoints. All remaining {@code /api/v1/**} and sensitive {@code /actuator/**} endpoints
 * require a valid RS256 bearer access JWT. Fine-grained role and resource authorization remains the
 * responsibility of each owning downstream microservice.
 */
@Configuration
@RequiredArgsConstructor
public class SecurityConfiguration {

    private final GatewayProperties properties;
    private final EdgeJwtAuthenticationFilter edgeJwtAuthenticationFilter;
    private final GatewayMetrics metrics;
    private final GatewayErrorResponseWriter errorResponseWriter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) {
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
                                            metrics.recordAuthRejected(
                                                    GatewayErrorCodes.UNAUTHORIZED);
                                            errorResponseWriter.write(
                                                    response,
                                                    HttpStatus.UNAUTHORIZED,
                                                    GatewayErrorCodes.UNAUTHORIZED,
                                                    "Authentication is required");
                                        })
                                .accessDeniedHandler((_, response, _) ->
                                        errorResponseWriter.write(
                                                response,
                                                HttpStatus.FORBIDDEN,
                                                GatewayErrorCodes.FORBIDDEN_ROLE,
                                                "Access denied")))
                .addFilterBefore(
                        edgeJwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    /**
     * Prevents Spring Boot from auto-registering {@link EdgeJwtAuthenticationFilter} in the root
     * servlet filter chain so it executes exclusively within the Spring Security filter chain.
     */
    @Bean
    public FilterRegistrationBean<EdgeJwtAuthenticationFilter>
            edgeJwtAuthenticationFilterRegistration() {
        FilterRegistrationBean<EdgeJwtAuthenticationFilter> registration =
                new FilterRegistrationBean<>(edgeJwtAuthenticationFilter);
        registration.setEnabled(false);
        return registration;
    }

    /** Builds the central CORS policy from {@code cazka.gateway.cors.*}. */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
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
