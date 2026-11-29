package com.quickcommerce.order.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.quickcommerce.order.config.SecurityConfig;
import com.quickcommerce.order.dto.requestDto.AddressRequest;
import com.quickcommerce.order.dto.responsetDto.CheckoutResult;
import com.quickcommerce.order.dto.responsetDto.OrderItemResponse;
import com.quickcommerce.order.dto.responsetDto.OrderResponse;
import com.quickcommerce.order.exception.*;
import com.quickcommerce.order.service.OrderService;
import java.time.Instant;
import java.util.List;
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

@WebMvcTest(value = OrderController.class,
        properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
@Import(SecurityConfig.class)
class OrderControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean OrderService service;
    @MockitoBean JwtDecoder jwtDecoder;

    private static final String CHECKOUT = """
            {"deliveryAddress":{"line":"12 MG Road","latitude":24.5854,"longitude":73.7125}}
            """;
    private static final OrderResponse ORDER = new OrderResponse("o-1", "STOCK_RESERVED",
            List.of(new OrderItemResponse(10L, "MILK-1L", "Milk 1L", 2, 6500)),
            13000, 2500, 15500, new AddressRequest("12 MG Road", 24.5854, 73.7125),
            Instant.parse("2026-11-27T10:10:00Z"), Instant.parse("2026-11-27T10:00:00Z"));

    private JwtRequestPostProcessor customer(String userId) {
        return jwt().jwt(j -> j.subject(userId)).authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    private JwtRequestPostProcessor admin(String userId) {
        return jwt().jwt(j -> j.subject(userId)).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder checkout(
            JwtRequestPostProcessor user, String body) {
        return post("/api/v1/orders/checkout").with(user).header("Idempotency-Key", "key-1")
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void withoutATokenReturns401() throws Exception {
        mvc.perform(post("/api/v1/orders/checkout").header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON).content(CHECKOUT))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anAdminCannotCheckOut() throws Exception {
        mvc.perform(checkout(admin("9"), CHECKOUT)).andExpect(status().isForbidden());
    }

    @Test
    void aFirstCheckoutReturns201() throws Exception {
        when(service.checkout(eq(5L), eq("key-1"), any())).thenReturn(new CheckoutResult(ORDER, true));

        mvc.perform(checkout(customer("5"), CHECKOUT))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").value("o-1"))
                .andExpect(jsonPath("$.totalPaise").value(15500));
    }

    @Test
    void aRepeatedCheckoutReturns200() throws Exception {
        when(service.checkout(eq(5L), eq("key-1"), any())).thenReturn(new CheckoutResult(ORDER, false));

        mvc.perform(checkout(customer("5"), CHECKOUT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value("o-1"));
    }

    @Test
    void aMissingIdempotencyKeyReturns400() throws Exception {
        mvc.perform(post("/api/v1/orders/checkout").with(customer("5"))
                        .contentType(MediaType.APPLICATION_JSON).content(CHECKOUT))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aMissingAddressReturns400() throws Exception {
        mvc.perform(checkout(customer("5"), "{}")).andExpect(status().isBadRequest());
    }

    @Test
    void anImpossibleLatitudeReturns400() throws Exception {
        mvc.perform(checkout(customer("5"), """
                        {"deliveryAddress":{"line":"12 MG Road","latitude":123.0,"longitude":73.7}}
                        """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anEmptyCartReturns400() throws Exception {
        when(service.checkout(eq(5L), eq("key-1"), any())).thenThrow(new EmptyCartException());
        mvc.perform(checkout(customer("5"), CHECKOUT)).andExpect(status().isBadRequest());
    }

    @Test
    void notEnoughStockReturns409() throws Exception {
        when(service.checkout(eq(5L), eq("key-1"), any())).thenThrow(new InsufficientStockException());
        mvc.perform(checkout(customer("5"), CHECKOUT)).andExpect(status().isConflict());
    }

    @Test
    void anUnavailableInventoryReturns503() throws Exception {
        when(service.checkout(eq(5L), eq("key-1"), any())).thenThrow(new InventoryUnavailableException());
        mvc.perform(checkout(customer("5"), CHECKOUT)).andExpect(status().isServiceUnavailable());
    }

    @Test
    void reusingAKeyForADifferentRequestReturns422() throws Exception {
        when(service.checkout(eq(5L), eq("key-1"), any())).thenThrow(new IdempotencyKeyReuseException());
        mvc.perform(checkout(customer("5"), CHECKOUT)).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void aCustomerReadsTheirOwnOrder() throws Exception {
        when(service.get("o-1", 5L, false)).thenReturn(ORDER);
        mvc.perform(get("/api/v1/orders/o-1").with(customer("5")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("STOCK_RESERVED"));
    }

    @Test
    void anAdminReadsAnyOrder() throws Exception {
        when(service.get("o-1", 9L, true)).thenReturn(ORDER);
        mvc.perform(get("/api/v1/orders/o-1").with(admin("9"))).andExpect(status().isOk());
    }

    @Test
    void anUnknownOrderReturns404() throws Exception {
        when(service.get("nope", 5L, false)).thenThrow(new OrderNotFoundException());
        mvc.perform(get("/api/v1/orders/nope").with(customer("5"))).andExpect(status().isNotFound());
    }

    @Test
    void aCustomerListsTheirOrders() throws Exception {
        when(service.listMine(5L)).thenReturn(List.of(ORDER));
        mvc.perform(get("/api/v1/orders").with(customer("5")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderId").value("o-1"));
    }

    @Test
    void cancellingReturns200() throws Exception {
        when(service.cancel("o-1", 5L)).thenReturn(new OrderResponse("o-1", "CANCELLED", ORDER.items(),
                13000, 2500, 15500, ORDER.deliveryAddress(), ORDER.reservedUntil(), ORDER.createdAt()));

        mvc.perform(post("/api/v1/orders/o-1/cancel").with(customer("5")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void anOrderThatCannotBeCancelledReturns409() throws Exception {
        when(service.cancel("o-1", 5L)).thenThrow(new OrderNotCancellableException());
        mvc.perform(post("/api/v1/orders/o-1/cancel").with(customer("5"))).andExpect(status().isConflict());
    }
}