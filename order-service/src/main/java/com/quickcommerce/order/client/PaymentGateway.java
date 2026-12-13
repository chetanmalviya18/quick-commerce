package com.quickcommerce.order.client;

import com.quickcommerce.order.exception.PaymentServiceUnavailableException;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentGateway {
    private final PaymentClient client;

    /** Asks the Payment service to refund an order's payment. Safe to repeat. A missing payment counts as nothing to refund. */
    public void refund(String orderId) {
        try {
            client.refund(orderId);
        } catch (FeignException.NotFound e) {
            log.warn("No payment to refund for order {}", orderId);
        } catch (FeignException e) {
            log.error("Payment refund call failed: status={}", e.status());
            throw new PaymentServiceUnavailableException();
        }
    }
}