package com.quickcommerce.payment.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.quickcommerce.payment.config.SecurityConfig;
import com.quickcommerce.payment.dto.responseDto.PaymentResponse;
import com.quickcommerce.payment.dto.responseDto.PaymentResult;
import com.quickcommerce.payment.exception.*;
import com.quickcommerce.payment.service.PaymentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(value = PaymentController.class,
        properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
@Import(SecurityConfig.class)
class PaymentControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean PaymentService service;
    @MockitoBean JwtDecoder jwtDecoder;

    private static final String BODY = """
            {"orderId":"o-1"}
            """;
    private static final PaymentResponse PAYMENT =
            new PaymentResponse("p-1", "o-1", "CREATED", "order_AAA", 15500, "INR", "rzp_test_key");

    private JwtRequestPostProcessor customer(String userId) {
        return SecurityMockMvcRequestPostProcessors.jwt().jwt(j -> j.subject(userId)).authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    private JwtRequestPostProcessor admin(String userId) {
        return SecurityMockMvcRequestPostProcessors.jwt().jwt(j -> j.subject(userId)).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    @Test
    void withoutATokenReturns401() throws Exception {
        mvc.perform(post("/api/v1/payments").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anAdminCannotCreateAPayment() throws Exception {
        mvc.perform(post("/api/v1/payments").with(admin("9")).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void aNewPaymentReturns201WithWhatCheckoutNeeds() throws Exception {
        when(service.create(eq("o-1"), eq(5L))).thenReturn(new PaymentResult(PAYMENT, true));

        mvc.perform(post("/api/v1/payments").with(customer("5")).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.razorpayOrderId").value("order_AAA"))
                .andExpect(jsonPath("$.amountPaise").value(15500))
                .andExpect(jsonPath("$.razorpayKeyId").value("rzp_test_key"));
    }

    @Test
    void anExistingPaymentReturns200() throws Exception {
        when(service.create(eq("o-1"), eq(5L))).thenReturn(new PaymentResult(PAYMENT, false));

        mvc.perform(post("/api/v1/payments").with(customer("5")).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
    }

    @Test
    void aMissingOrderIdReturns400() throws Exception {
        mvc.perform(post("/api/v1/payments").with(customer("5")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anUnknownOrderReturns404() throws Exception {
        when(service.create(any(), eq(5L))).thenThrow(new OrderNotFoundException());
        mvc.perform(post("/api/v1/payments").with(customer("5")).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void anOrderThatCannotBePaidReturns409() throws Exception {
        when(service.create(any(), eq(5L))).thenThrow(new OrderNotPayableException());
        mvc.perform(post("/api/v1/payments").with(customer("5")).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict());
    }

    @Test
    void aRazorpayFailureReturns502() throws Exception {
        when(service.create(any(), eq(5L))).thenThrow(new PaymentProviderException());
        mvc.perform(post("/api/v1/payments").with(customer("5")).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadGateway());
    }

    @Test
    void anUnavailableOrderServiceReturns503() throws Exception {
        when(service.create(any(), eq(5L))).thenThrow(new OrderServiceUnavailableException());
        mvc.perform(post("/api/v1/payments").with(customer("5")).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void aCustomerReadsTheirOwnPayment() throws Exception {
        when(service.getForOrder("o-1", 5L, false)).thenReturn(PAYMENT);
        mvc.perform(get("/api/v1/payments/order/o-1").with(customer("5")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value("p-1"));
    }

    @Test
    void anAdminReadsAnyPayment() throws Exception {
        when(service.getForOrder("o-1", 9L, true)).thenReturn(PAYMENT);
        mvc.perform(get("/api/v1/payments/order/o-1").with(admin("9"))).andExpect(status().isOk());
    }

    @Test
    void anUnknownPaymentReturns404() throws Exception {
        when(service.getForOrder("nope", 5L, false)).thenThrow(new PaymentNotFoundException());
        mvc.perform(get("/api/v1/payments/order/nope").with(customer("5"))).andExpect(status().isNotFound());
    }
}