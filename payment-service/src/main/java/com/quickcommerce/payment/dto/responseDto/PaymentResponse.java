package com.quickcommerce.payment.dto.responseDto;

/** Everything the customer's app needs to open Razorpay Checkout. The key ID is public by design. */
public record PaymentResponse(String paymentId, String orderId, String status, String razorpayOrderId,
                              long amountPaise, String currency, String razorpayKeyId) {}
