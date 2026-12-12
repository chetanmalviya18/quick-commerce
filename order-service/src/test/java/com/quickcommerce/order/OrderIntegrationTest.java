package com.quickcommerce.order;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
import com.quickcommerce.order.cart.CartStore;
import com.quickcommerce.order.client.InventoryGateway;
import com.quickcommerce.order.dto.responsetDto.ProductInfo;
import com.quickcommerce.order.dto.responsetDto.ReservationInfo;
import com.quickcommerce.order.exception.InsufficientStockException;
import com.quickcommerce.order.exception.InventoryUnavailableException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:orderdb2;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.kafka.listener.auto-startup=false",
        "app.service-account.email=svc@internal.local",
        "app.service-account.password=secret",
        "app.cart.max-quantity-per-item=20",
        "app.cart.max-items=50",
        "app.cart.ttl-days=7",
        "app.order.delivery-fee-paise=2500",
        "app.order.sweep-interval-ms=3600000",
        "app.order.stale-created-minutes=2"
})
@AutoConfigureMockMvc
class OrderIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired CartStore carts;
    @MockitoBean InventoryGateway inventory;
    @MockitoBean JwtDecoder jwtDecoder;

    @TestConfiguration
    static class InMemoryCart {
        @Bean
        @Primary
        CartStore cartStore() {
            return new InMemoryCartStore();
        }
    }

    private static final String ADDRESS = """
            {"deliveryAddress":{"line":"12 MG Road","latitude":24.5854,"longitude":73.7125}}
            """;
    private static final String OTHER_ADDRESS = """
            {"deliveryAddress":{"line":"99 Other Street","latitude":10.0,"longitude":20.0}}
            """;

    private JwtRequestPostProcessor customer(long userId) {
        return jwt().jwt(j -> j.subject(String.valueOf(userId)))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    private JwtRequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("9")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private ReservationInfo held() {
        return new ReservationInfo("x", "HELD", Instant.now().plus(10, ChronoUnit.MINUTES), List.of());
    }

    private void fillCart(long userId) {
        carts.setQuantity(userId, 10L, 2);
        when(inventory.getProduct(10L)).thenReturn(new ProductInfo(10L, "MILK-1L", "Milk 1L", 6500, 40));
    }

    private MvcResult checkout(long userId, String key, String body, int expectedStatus) throws Exception {
        return mvc.perform(post("/api/v1/orders/checkout").with(customer(userId))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is(expectedStatus))
                .andReturn();
    }

    private String orderId(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.orderId");
    }

    @Test
    void checkoutCreatesAnOrderAndClearsTheCart() throws Exception {
        fillCart(201L);
        when(inventory.reserve(anyString(), anyList())).thenReturn(held());

        mvc.perform(post("/api/v1/orders/checkout").with(customer(201L)).header("Idempotency-Key", "it-1")
                        .contentType(MediaType.APPLICATION_JSON).content(ADDRESS))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("STOCK_RESERVED"))
                .andExpect(jsonPath("$.totalPaise").value(15500));

        assertTrue(carts.get(201L).isEmpty());
    }

    @Test
    void repeatingTheCheckoutReturnsTheSameOrderAndReservesOnlyOnce() throws Exception {
        fillCart(202L);
        when(inventory.reserve(anyString(), anyList())).thenReturn(held());

        String first = orderId(checkout(202L, "it-2", ADDRESS, 201));
        String second = orderId(checkout(202L, "it-2", ADDRESS, 200));

        assertEquals(first, second);
        verify(inventory, times(1)).reserve(anyString(), anyList());
    }

    @Test
    void theSameKeyWithADifferentAddressReturns422() throws Exception {
        fillCart(203L);
        when(inventory.reserve(anyString(), anyList())).thenReturn(held());

        checkout(203L, "it-3", ADDRESS, 201);
        checkout(203L, "it-3", OTHER_ADDRESS, 422);
    }

    @Test
    void notEnoughStockReturns409AndARepeatIsRefusedAgainWithTheCartKept() throws Exception {
        fillCart(204L);
        when(inventory.reserve(anyString(), anyList())).thenThrow(new InsufficientStockException());

        checkout(204L, "it-4", ADDRESS, 409);
        checkout(204L, "it-4", ADDRESS, 409);

        assertFalse(carts.get(204L).isEmpty());
    }

    @Test
    void aMissingIdempotencyKeyReturns400() throws Exception {
        fillCart(205L);
        mvc.perform(post("/api/v1/orders/checkout").with(customer(205L))
                        .contentType(MediaType.APPLICATION_JSON).content(ADDRESS))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cancellingReleasesTheStockAndIsSafeToRepeat() throws Exception {
        fillCart(206L);
        when(inventory.reserve(anyString(), anyList())).thenReturn(held());
        String orderId = orderId(checkout(206L, "it-6", ADDRESS, 201));

        mvc.perform(post("/api/v1/orders/" + orderId + "/cancel").with(customer(206L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(post("/api/v1/orders/" + orderId + "/cancel").with(customer(206L)))
                .andExpect(status().isOk());

        verify(inventory, times(1)).release(orderId);
    }

    @Test
    void onlyTheOwnerAndAnAdminCanReadAnOrder() throws Exception {
        fillCart(207L);
        when(inventory.reserve(anyString(), anyList())).thenReturn(held());
        String orderId = orderId(checkout(207L, "it-7", ADDRESS, 201));

        mvc.perform(get("/api/v1/orders/" + orderId).with(customer(207L))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/orders/" + orderId).with(customer(208L))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/orders/" + orderId).with(admin())).andExpect(status().isOk());
    }

    @Test
    void aRetryAfterAnInventoryFailureFinishesTheSameOrder() throws Exception {
        fillCart(209L);
        when(inventory.reserve(anyString(), anyList()))
                .thenThrow(new InventoryUnavailableException())
                .thenReturn(held());

        checkout(209L, "it-8", ADDRESS, 503);
        assertFalse(carts.get(209L).isEmpty());

        mvc.perform(post("/api/v1/orders/checkout").with(customer(209L)).header("Idempotency-Key", "it-8")
                        .contentType(MediaType.APPLICATION_JSON).content(ADDRESS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("STOCK_RESERVED"));
        assertTrue(carts.get(209L).isEmpty());
    }
}