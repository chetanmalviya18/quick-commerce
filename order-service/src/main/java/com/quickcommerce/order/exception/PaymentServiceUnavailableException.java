package com.quickcommerce.order.exception;

public class PaymentServiceUnavailableException extends RuntimeException {
    public PaymentServiceUnavailableException() {
        super("Payment service is unavailable");
    }
}
