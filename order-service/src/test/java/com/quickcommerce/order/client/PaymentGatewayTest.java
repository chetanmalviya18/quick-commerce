package com.quickcommerce.order.client;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import com.quickcommerce.order.dto.responsetDto.PaymentInfo;
import com.quickcommerce.order.exception.PaymentServiceUnavailableException;
import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PaymentGatewayTest {
    private final PaymentClient client = mock(PaymentClient.class);
    private final PaymentGateway gateway = new PaymentGateway(client);

    private Request request() {
        return Request.create(Request.HttpMethod.POST, "/api/v1/payments/order/o-1/refund", Map.of(), null,
                new RequestTemplate());
    }

    @Test
    void refundAsksThePaymentServiceToRefundTheOrder() {
        when(client.refund("o-1")).thenReturn(new PaymentInfo("o-1", "REFUNDED"));

        gateway.refund("o-1");

        verify(client).refund("o-1");
    }

    @Test
    void aMissingPaymentIsNotAnError() {
        when(client.refund(anyString())).thenThrow(new FeignException.NotFound("nf", request(), null, Map.of()));

        assertDoesNotThrow(() -> gateway.refund("o-1"));
    }

    @Test
    void anyOtherFailureBecomesPaymentServiceUnavailable() {
        when(client.refund(anyString()))
                .thenThrow(new FeignException.InternalServerError("boom", request(), null, Map.of()));

        assertThrows(PaymentServiceUnavailableException.class, () -> gateway.refund("o-1"));
    }
}