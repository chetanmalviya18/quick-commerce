package com.quickcommerce.order.client;

import com.quickcommerce.order.dto.requestDto.ReserveRequest;
import com.quickcommerce.order.dto.responsetDto.ProductInfo;
import com.quickcommerce.order.dto.responsetDto.ReservationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "inventory-service", configuration = ServiceAuthFeignConfig.class)
public interface InventoryClient {

    @GetMapping("/api/v1/products/{id}")
    ProductInfo getProduct(@PathVariable("id") long id);

    @PostMapping("/api/v1/reservations")
    ReservationInfo reserve(@RequestBody ReserveRequest request);

    @PostMapping("/api/v1/reservations/{orderId}/release")
    ReservationInfo release(@PathVariable("orderId") String orderId);

    @PostMapping("/api/v1/reservations/{orderId}/confirm")
    ReservationInfo confirm(@PathVariable("orderId") String orderId);
}
