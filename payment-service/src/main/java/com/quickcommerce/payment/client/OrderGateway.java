package com.quickcommerce.payment.client;

import com.quickcommerce.payment.dto.responseDto.OrderInfo;
import com.quickcommerce.payment.exception.OrderNotFoundException;
import com.quickcommerce.payment.exception.OrderServiceUnavailableException;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Talks to order-service (via Feign) and turns HTTP/network errors into clean service exceptions.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderGateway {
    private final OrderClient client;

    public OrderInfo getOrder(String orderId) {
        try {
            return client.getOrder(orderId);
        } catch (FeignException.NotFound e) {
            throw new OrderNotFoundException();
        } catch (FeignException e) {
            log.error("Order service call failed: status={}", e.status());
            throw new OrderServiceUnavailableException();
        }
    }
}
