package com.quickcommerce.payment.event;

public record PaymentConfirmedEvent(String eventId, String orderId, String paymentId,
                                    String razorpayPaymentId, long amountPaise, String occurredAt) {}
