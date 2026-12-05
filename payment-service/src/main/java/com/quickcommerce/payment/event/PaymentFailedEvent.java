package com.quickcommerce.payment.event;

public record PaymentFailedEvent(String eventId, String orderId, String razorpayPaymentId,
                                 String reason, String occurredAt) {}
