package com.quickcommerce.payment.client;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.quickcommerce.payment.dto.responseDto.OrderInfo;
import com.quickcommerce.payment.exception.OrderNotFoundException;
import com.quickcommerce.payment.exception.OrderServiceUnavailableException;
import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OrderGatewayTest {
    private final OrderClient client = mock(OrderClient.class);
    private final OrderGateway gateway = new OrderGateway(client);

    private Request request() {
        return Request.create(Request.HttpMethod.GET, "/api/v1/orders/o-1", Map.of(), null, new RequestTemplate());
    }

    @Test
    void returnsTheOrder() {
        OrderInfo order = new OrderInfo("o-1", "STOCK_RESERVED", 15500);
        when(client.getOrder("o-1")).thenReturn(order);
        assertEquals(order, gateway.getOrder("o-1"));
    }

    @Test
    void aMissingOrderBecomesOrderNotFound() {
        when(client.getOrder("o-1")).thenThrow(new FeignException.NotFound("nf", request(), null, Map.of()));
        assertThrows(OrderNotFoundException.class, () -> gateway.getOrder("o-1"));
    }

    @Test
    void anyOtherFailureBecomesOrderServiceUnavailable() {
        when(client.getOrder("o-1"))
                .thenThrow(new FeignException.InternalServerError("boom", request(), null, Map.of()));
        assertThrows(OrderServiceUnavailableException.class, () -> gateway.getOrder("o-1"));
    }
}