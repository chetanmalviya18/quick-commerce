package com.quickcommerce.payment.controller;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.quickcommerce.payment.config.SecurityConfig;
import com.quickcommerce.payment.dto.responseDto.PaymentResponse;
import com.quickcommerce.payment.exception.PaymentNotFoundException;
import com.quickcommerce.payment.exception.PaymentNotRefundableException;
import com.quickcommerce.payment.service.RefundService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(value = RefundController.class,
        properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
@Import(SecurityConfig.class)
class RefundControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean RefundService service;
    @MockitoBean JwtDecoder jwtDecoder;

    private static final PaymentResponse REFUNDED =
            new PaymentResponse("p-1", "o-1", "REFUNDED", "order_AAA", 15500, "INR", "rzp_test_key");

    private JwtRequestPostProcessor as(String authority) {
        return jwt().authorities(new SimpleGrantedAuthority(authority));
    }

    @Test
    void anAdminCanRefund() throws Exception {
        when(service.refund("o-1")).thenReturn(REFUNDED);

        mvc.perform(post("/api/v1/payments/order/o-1/refund").with(as("ROLE_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"));
    }

    @Test
    void aServiceAccountCanRefund() throws Exception {
        when(service.refund("o-1")).thenReturn(REFUNDED);
        mvc.perform(post("/api/v1/payments/order/o-1/refund").with(as("ROLE_SERVICE"))).andExpect(status().isOk());
    }

    @Test
    void aCustomerCannotRefund() throws Exception {
        mvc.perform(post("/api/v1/payments/order/o-1/refund").with(as("ROLE_CUSTOMER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void aPaymentThatCannotBeRefundedReturns409() throws Exception {
        when(service.refund("o-1")).thenThrow(new PaymentNotRefundableException());
        mvc.perform(post("/api/v1/payments/order/o-1/refund").with(as("ROLE_ADMIN"))).andExpect(status().isConflict());
    }

    @Test
    void anUnknownOrderReturns404() throws Exception {
        when(service.refund("nope")).thenThrow(new PaymentNotFoundException());
        mvc.perform(post("/api/v1/payments/order/nope/refund").with(as("ROLE_ADMIN"))).andExpect(status().isNotFound());
    }
}