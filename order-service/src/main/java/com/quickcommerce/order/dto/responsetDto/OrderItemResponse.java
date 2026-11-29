package com.quickcommerce.order.dto.responsetDto;

public record OrderItemResponse(long productId, String sku, String name, int quantity, long unitPricePaise) {}
