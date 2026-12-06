package com.quickcommerce.payment.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.quickcommerce.payment.config.SecurityConfig;
import com.quickcommerce.payment.dto.responseDto.PaymentResponse;
import com.quickcommerce.payment.exception.InvalidSignatureException;
import com.quickcommerce.payment.exception.PaymentNotFoundException;
import com.quickcommerce.payment.service.PaymentVerificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(value = PaymentVerificationController.class,
        properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
@Import(SecurityConfig.class)
class PaymentVerificationControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean PaymentVerificationService service;
    @MockitoBean JwtDecoder jwtDecoder;

    private static final String BODY = """
            {"razorpayOrderId":"order_AAA","razorpayPaymentId":"pay_1","razorpaySignature":"sig"}
            """;
    private static final PaymentResponse CAPTURED =
            new PaymentResponse("p-1", "o-1", "CAPTURED", "order_AAA", 15500, "INR", "rzp_test_key");

    private JwtRequestPostProcessor customer(String userId) {
        return jwt().jwt(j -> j.subject(userId)).authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    @Test
    void withoutATokenReturns401() throws Exception {
        mvc.perform(post("/api/v1/payments/verify").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anAdminCannotUseTheCustomerConfirmation() throws Exception {
        mvc.perform(post("/api/v1/payments/verify")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void aValidConfirmationReturnsThePayment() throws Exception {
        when(service.verify(any(), eq(5L))).thenReturn(CAPTURED);

        mvc.perform(post("/api/v1/payments/verify").with(customer("5"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CAPTURED"));
    }

    @Test
    void aBadSignatureReturns401() throws Exception {
        when(service.verify(any(), eq(5L))).thenThrow(new InvalidSignatureException());

        mvc.perform(post("/api/v1/payments/verify").with(customer("5"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anUnknownPaymentReturns404() throws Exception {
        when(service.verify(any(), eq(5L))).thenThrow(new PaymentNotFoundException());

        mvc.perform(post("/api/v1/payments/verify").with(customer("5"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void aMissingFieldReturns400() throws Exception {
        mvc.perform(post("/api/v1/payments/verify").with(customer("5"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"razorpayOrderId\":\"order_AAA\"}"))
                .andExpect(status().isBadRequest());
    }
}