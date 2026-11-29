package com.quickcommerce.order.dto.responsetDto;

import java.time.Instant;
import java.util.List;

public record ReservationInfo(String orderId, String status, Instant expiresAt, List<ReserveLine> items) {}
