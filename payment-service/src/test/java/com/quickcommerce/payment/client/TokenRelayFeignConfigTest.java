package com.quickcommerce.payment.client;

import static org.junit.jupiter.api.Assertions.*;

import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class TokenRelayFeignConfigTest {
    private final RequestInterceptor interceptor = new TokenRelayFeignConfig().tokenRelayInterceptor();

    @AfterEach
    void clearTheSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void passesTheCallersTokenOn() {
        Jwt jwt = Jwt.withTokenValue("abc.def.ghi").header("alg", "none").subject("5").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertEquals("Bearer abc.def.ghi", template.headers().get("Authorization").iterator().next());
    }

    @Test
    void addsNothingWhenNobodyIsLoggedIn() {
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertNull(template.headers().get("Authorization"));
    }
}