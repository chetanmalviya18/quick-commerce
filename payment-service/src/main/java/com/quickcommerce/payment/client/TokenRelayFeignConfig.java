package com.quickcommerce.payment.client;

import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Deliberately not marked @Configuration, so it applies only to the client that names it. */
public class TokenRelayFeignConfig {

    @Bean
    public RequestInterceptor tokenRelayInterceptor() {
        return template ->  {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if(authentication instanceof JwtAuthenticationToken jwt) {
                template.header("Authorization", "Bearer " + jwt.getToken().getTokenValue());
            }
        };
    }
}
