package com.quickcommerce.order.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PaymentFailedMessage(String eventId, String orderId, String razorpayPaymentId,
                                   String reason, String occurredAt) {}