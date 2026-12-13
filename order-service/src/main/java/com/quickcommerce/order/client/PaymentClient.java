package com.quickcommerce.order.client;

import com.quickcommerce.order.dto.responsetDto.PaymentInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

@FeignClient(name = "payment-service", configuration = ServiceAuthFeignConfig.class)
public interface PaymentClient {

    @PostMapping("/api/v1/payments/order/{orderId}/refund")
    PaymentInfo refund(@PathVariable("orderId") String orderId);
}