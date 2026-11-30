package com.cazka.gateway.config;

import static org.springframework.cloud.gateway.server.mvc.filter.AfterFilterFunctions.removeResponseHeader;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.removeRequestHeader;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.web.servlet.function.RequestPredicates.method;
import static org.springframework.web.servlet.function.RequestPredicates.path;

import com.cazka.gateway.common.headers.GatewayHeaders;
import com.cazka.gateway.routing.PublicRouteCatalog;
import com.cazka.gateway.routing.PublicRouteCatalog.EndpointSpec;
import com.cazka.gateway.routing.PublicRouteCatalog.RouteGroup;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.servlet.function.RequestPredicate;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

/**
 * Registers Spring Cloud Gateway Server WebMVC public routes from {@link PublicRouteCatalog} in
 * deterministic precedence order and applies cross-cutting edge filters (trusted header stripping
 * and {@code X-Request-Id} deduplication) alongside configured downstream HTTP timeouts.
 */
@Configuration
public class GatewayRouteConfiguration {

    /**
     * Builds the ordered {@link RouterFunction} for every allowlisted public endpoint in {@link
     * PublicRouteCatalog}.
     */
    @Bean
    public RouterFunction<ServerResponse> cazkaPublicRoutes(PublicRouteCatalog catalog) {
        RouterFunction<ServerResponse> composite = null;
        for (RouteGroup group : catalog.getRouteGroups()) {
            RouterFunction<ServerResponse> groupRoute = buildRoute(group);
            composite = composite == null ? groupRoute : composite.and(groupRoute);
        }
        if (composite == null) {
            throw new IllegalStateException("PublicRouteCatalog must define at least one route");
        }
        return composite;
    }

    /**
     * Provides the {@link ClientHttpRequestFactory} consumed by Spring Cloud Gateway Server WebMVC
     * with connect and read timeouts bound from {@code cazka.gateway.http.*}.
     */
    @Bean
    public ClientHttpRequestFactory gatewayClientHttpRequestFactory(GatewayProperties properties) {
        GatewayProperties.Http httpProps = properties.getGateway().getHttp();
        HttpClient httpClient =
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofMillis(httpProps.getConnectTimeoutMs()))
                        .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(httpProps.getReadTimeoutMs()));
        return requestFactory;
    }

    private RouterFunction<ServerResponse> buildRoute(RouteGroup group) {
        RequestPredicate predicate = toPredicate(group);
        var builder =
                route(group.getRouteId())
                        .route(predicate, http())
                        .before(uri(group.getTargetUri()));
        for (String untrustedHeader : GatewayHeaders.UNTRUSTED_IDENTITY_HEADERS) {
            builder = builder.before(removeRequestHeader(untrustedHeader));
        }
        return builder.after(removeResponseHeader(GatewayHeaders.REQUEST_ID)).build();
    }

    private RequestPredicate toPredicate(RouteGroup group) {
        RequestPredicate combined = null;
        for (EndpointSpec endpoint : group.getEndpoints()) {
            RequestPredicate single =
                    method(endpoint.getMethod()).and(path(endpoint.getPathPattern()));
            combined = combined == null ? single : combined.or(single);
        }
        if (combined == null) {
            throw new IllegalStateException(
                    "Route group must contain at least one endpoint: " + group.getRouteId());
        }
        return combined;
    }
}
