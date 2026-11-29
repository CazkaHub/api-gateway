package com.cazka.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
class ApiGatewayApplicationTests {

    @DynamicPropertySource
    static void jwtProps(DynamicPropertyRegistry registry) {
        registry.add("cazka.security.jwt.public-key", TestJwtSupport::publicKeyPem);
    }

    @Test
    void contextLoads() {}
}
