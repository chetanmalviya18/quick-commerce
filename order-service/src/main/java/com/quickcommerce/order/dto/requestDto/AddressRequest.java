package com.quickcommerce.order.dto.requestDto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AddressRequest(@NotBlank @Size(max = 255) String line,
                             @DecimalMin("-90.0") @DecimalMax("90.0") double latitude,
                             @DecimalMin("-180.0") @DecimalMax("180.0") double longitude) {}
