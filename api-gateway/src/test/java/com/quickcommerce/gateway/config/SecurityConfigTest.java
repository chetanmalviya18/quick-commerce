package com.quickcommerce.gateway.config;

import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;

@WebFluxTest(properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false",
        "app.cors.allowed-origins=http://localhost:5173"
})
@Import(SecurityConfig.class)
class SecurityConfigTest {

    @Autowired
    WebTestClient client;

    @MockitoBean
    ReactiveJwtDecoder jwtDecoder;

    @Test
    void theRazorpayWebhookPathIsNotBlockedBySecurity() {
        client.post().uri("/api/v1/payments/webhook/razorpay").exchange()
                .expectStatus().value(status -> assertNotEquals(401, status.intValue()));
    }
}