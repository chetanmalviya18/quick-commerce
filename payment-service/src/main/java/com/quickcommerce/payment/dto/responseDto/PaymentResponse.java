package com.quickcommerce.payment.dto.responseDto;

import com.quickcommerce.payment.model.Payment;

/** Everything the customer's app needs to open Razorpay Checkout. The key ID is public by design. */
public record PaymentResponse(String paymentId, String orderId, String status, String razorpayOrderId,
                              long amountPaise, String currency, String razorpayKeyId) {

    public static PaymentResponse from(Payment payment, String razorpayKeyId) {
        return new PaymentResponse(payment.getPublicId(), payment.getOrderId(), payment.getStatus().name(),
                payment.getRazorpayOrderId(), payment.getAmountPaise(), payment.getCurrency(), razorpayKeyId);
    }
}
