package com.quickcommerce.payment;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.quickcommerce.payment.client.OrderGateway;
import com.quickcommerce.payment.dto.responseDto.OrderInfo;
import com.quickcommerce.payment.exception.OrderNotFoundException;
import com.quickcommerce.payment.exception.PaymentProviderException;
import com.quickcommerce.payment.provider.RazorpayGateway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration",
        "spring.datasource.url=jdbc:h2:mem:paymentdb;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "app.razorpay.base-url=https://api.razorpay.com/v1",
        "app.razorpay.key-id=rzp_test_key",
        "app.razorpay.key-secret=secret",
        "app.razorpay.webhook-secret=hook",
        "app.outbox.interval-ms=3600000"
})
@AutoConfigureMockMvc
class PaymentIntegrationTest {
    @Autowired MockMvc mvc;
    @MockitoBean OrderGateway orders;
    @MockitoBean RazorpayGateway razorpay;
    @MockitoBean KafkaTemplate<String, String> kafka;
    @MockitoBean JwtDecoder jwtDecoder;

    private JwtRequestPostProcessor customer(long userId) {
        return jwt().jwt(j -> j.subject(String.valueOf(userId)))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    private JwtRequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("9")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private String body(String orderId) {
        return "{\"orderId\":\"" + orderId + "\"}";
    }

    @Test
    void aCustomerCreatesAPaymentAndItIsStored() throws Exception {
        when(orders.getOrder("order-int-1")).thenReturn(new OrderInfo("order-int-1", "STOCK_RESERVED", 15500));
        when(razorpay.createOrder(eq(15500L), anyString(), eq("order-int-1"))).thenReturn("order_INT1");

        mvc.perform(post("/api/v1/payments").with(customer(301)).contentType(MediaType.APPLICATION_JSON)
                        .content(body("order-int-1")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.razorpayOrderId").value("order_INT1"))
                .andExpect(jsonPath("$.amountPaise").value(15500))
                .andExpect(jsonPath("$.razorpayKeyId").value("rzp_test_key"));

        mvc.perform(get("/api/v1/payments/order/order-int-1").with(customer(301)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CREATED"));
    }

    @Test
    void askingAgainReturnsTheSamePaymentAndCallsRazorpayOnlyOnce() throws Exception {
        when(orders.getOrder("order-int-2")).thenReturn(new OrderInfo("order-int-2", "STOCK_RESERVED", 15500));
        when(razorpay.createOrder(anyLong(), anyString(), anyString())).thenReturn("order_INT2");

        mvc.perform(post("/api/v1/payments").with(customer(302)).contentType(MediaType.APPLICATION_JSON)
                        .content(body("order-int-2")))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/payments").with(customer(302)).contentType(MediaType.APPLICATION_JSON)
                        .content(body("order-int-2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.razorpayOrderId").value("order_INT2"));

        verify(razorpay, times(1)).createOrder(anyLong(), anyString(), anyString());
    }

    @Test
    void anOrderThatCannotBePaidReturns409() throws Exception {
        when(orders.getOrder("order-int-3")).thenReturn(new OrderInfo("order-int-3", "CANCELLED", 15500));

        mvc.perform(post("/api/v1/payments").with(customer(303)).contentType(MediaType.APPLICATION_JSON)
                        .content(body("order-int-3")))
                .andExpect(status().isConflict());
    }

    @Test
    void someoneElsesOrderReturns404() throws Exception {
        when(orders.getOrder("order-int-4")).thenThrow(new OrderNotFoundException());

        mvc.perform(post("/api/v1/payments").with(customer(304)).contentType(MediaType.APPLICATION_JSON)
                        .content(body("order-int-4")))
                .andExpect(status().isNotFound());
    }

    @Test
    void aRazorpayFailureReturns502AndStoresNothing() throws Exception {
        when(orders.getOrder("order-int-5")).thenReturn(new OrderInfo("order-int-5", "STOCK_RESERVED", 15500));
        when(razorpay.createOrder(anyLong(), anyString(), anyString())).thenThrow(new PaymentProviderException());

        mvc.perform(post("/api/v1/payments").with(customer(305)).contentType(MediaType.APPLICATION_JSON)
                        .content(body("order-int-5")))
                .andExpect(status().isBadGateway());
        mvc.perform(get("/api/v1/payments/order/order-int-5").with(customer(305)))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyTheOwnerAndAnAdminCanReadAPayment() throws Exception {
        when(orders.getOrder("order-int-6")).thenReturn(new OrderInfo("order-int-6", "STOCK_RESERVED", 15500));
        when(razorpay.createOrder(anyLong(), anyString(), anyString())).thenReturn("order_INT6");
        mvc.perform(post("/api/v1/payments").with(customer(306)).contentType(MediaType.APPLICATION_JSON)
                .content(body("order-int-6"))).andExpect(status().isCreated());

        mvc.perform(get("/api/v1/payments/order/order-int-6").with(customer(306))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/payments/order/order-int-6").with(customer(307))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/payments/order/order-int-6").with(admin())).andExpect(status().isOk());
    }
}