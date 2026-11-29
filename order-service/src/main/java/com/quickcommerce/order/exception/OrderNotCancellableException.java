package com.quickcommerce.order.exception;

public class OrderNotCancellableException extends RuntimeException{
    public OrderNotCancellableException() {
        super("Order can no longer be cancelled");
    }
}
