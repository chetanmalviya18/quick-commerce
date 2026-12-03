package com.quickcommerce.payment.client;

import com.quickcommerce.payment.dto.responseDto.OrderInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "order-service", configuration = TokenRelayFeignConfig.class)
public interface OrderClient {

    @GetMapping("/api/v1/orders/{orderId}")
    OrderInfo getOrder(@PathVariable("orderId") String orderId);
}
