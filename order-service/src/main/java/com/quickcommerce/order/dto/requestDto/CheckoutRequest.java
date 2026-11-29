package com.quickcommerce.order.dto.requestDto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record CheckoutRequest(@NotNull @Valid AddressRequest deliveryAddress) {}