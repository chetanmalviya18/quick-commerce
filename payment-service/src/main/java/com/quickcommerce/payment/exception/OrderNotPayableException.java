package com.quickcommerce.payment.exception;

public class OrderNotPayableException extends RuntimeException{
    public OrderNotPayableException() {
        super("Order cannot be paid in its current state");
    }
}
