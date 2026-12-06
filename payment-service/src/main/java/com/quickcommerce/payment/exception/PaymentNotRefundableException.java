package com.quickcommerce.payment.exception;

public class PaymentNotRefundableException extends RuntimeException{
    public  PaymentNotRefundableException() {
        super("Payment cannot be refunded");
    }
}
