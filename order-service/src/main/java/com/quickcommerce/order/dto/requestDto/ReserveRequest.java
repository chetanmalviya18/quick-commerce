package com.quickcommerce.order.dto.requestDto;

import com.quickcommerce.order.dto.responsetDto.ReserveLine;

import java.util.List;

public record ReserveRequest(String orderId, List<ReserveLine> items) {
}
