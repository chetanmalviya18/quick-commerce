package com.quickcommerce.payment.exception;

public class OrderServiceUnavailableException extends RuntimeException{
    public OrderServiceUnavailableException() {
        super("Order service is unavailable");
    }
}
