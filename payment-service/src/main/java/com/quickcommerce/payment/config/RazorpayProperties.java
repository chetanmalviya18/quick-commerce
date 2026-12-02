package com.quickcommerce.payment.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.razorpay")
public record RazorpayProperties(@NotBlank String baseUrl,
                                 @NotBlank String keyId,
                                 @NotBlank String keySecret,
                                 String webhookSecret) {
}
