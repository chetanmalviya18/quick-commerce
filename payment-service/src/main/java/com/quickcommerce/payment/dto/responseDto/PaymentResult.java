package com.quickcommerce.payment.dto.responseDto;

/** The payment and whether this call created it (true) or returned an existing one (false). */
public record PaymentResult(PaymentResponse payment, boolean created) {}
