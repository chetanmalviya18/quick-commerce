package com.quickcommerce.order.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PaymentConfirmedMessage(String eventId, String orderId, String paymentId,
                                      String razorpayPaymentId, long amountPaise, String occurredAt) {}