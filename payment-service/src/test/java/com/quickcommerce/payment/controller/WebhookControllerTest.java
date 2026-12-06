package com.quickcommerce.payment.controller;

import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.quickcommerce.payment.config.SecurityConfig;
import com.quickcommerce.payment.exception.InvalidSignatureException;
import com.quickcommerce.payment.exception.InvalidWebhookException;
import com.quickcommerce.payment.service.WebhookOutcome;
import com.quickcommerce.payment.service.WebhookService;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(value = WebhookController.class,
        properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
@Import(SecurityConfig.class)
class WebhookControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean WebhookService service;
    @MockitoBean JwtDecoder jwtDecoder;

    private static final String BODY = "{\"event\":\"payment.captured\"}";

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder webhook() {
        return post("/api/v1/payments/webhook/razorpay")
                .header("X-Razorpay-Signature", "sig-1")
                .header("X-Razorpay-Event-Id", "evt-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY);
    }

    @Test
    void aWebhookNeedsNoLoginToken() throws Exception {
        when(service.handle(any(), any(), any())).thenReturn(WebhookOutcome.PROCESSED);

        mvc.perform(webhook())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("processed"));
    }

    @Test
    void aRepeatedEventIsAcknowledged() throws Exception {
        when(service.handle(any(), any(), any())).thenReturn(WebhookOutcome.DUPLICATE);

        mvc.perform(webhook())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("duplicate"));
    }

    @Test
    void aBadSignatureReturns401() throws Exception {
        when(service.handle(any(), any(), any())).thenThrow(new InvalidSignatureException());
        mvc.perform(webhook()).andExpect(status().isUnauthorized());
    }

    @Test
    void unreadableInputReturns400() throws Exception {
        when(service.handle(any(), any(), any())).thenThrow(new InvalidWebhookException());
        mvc.perform(webhook()).andExpect(status().isBadRequest());
    }

    @Test
    void theExactBodyAndTheHeadersReachTheService() throws Exception {
        when(service.handle(any(), any(), any())).thenReturn(WebhookOutcome.IGNORED);

        mvc.perform(webhook()).andExpect(status().isOk());

        verify(service).handle(aryEq(BODY.getBytes(StandardCharsets.UTF_8)), eq("sig-1"), eq("evt-1"));
    }
}