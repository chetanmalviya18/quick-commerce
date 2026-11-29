package com.quickcommerce.order.dto.responsetDto;

/** The order, and whether this call created it (true) or replayed an earlier call (false). */
public record CheckoutResult(OrderResponse order, boolean created) {}
