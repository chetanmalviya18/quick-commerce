package com.quickcommerce.order.dto.responsetDto;

import com.quickcommerce.order.dto.requestDto.AddressRequest;

import java.time.Instant;
import java.util.List;

public record OrderResponse(String orderId, String status, List<OrderItemResponse> items,
                            long subtotalPaise, long deliveryFeePaise, long totalPaise,
                            AddressRequest deliveryAddress, Instant reservedUntil, Instant createdAt) {}
