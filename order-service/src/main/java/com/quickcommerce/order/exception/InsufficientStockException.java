package com.quickcommerce.order.exception;

public class InsufficientStockException extends RuntimeException{
    public InsufficientStockException() {
        super("Not enough stock for one or more items");
    }
}
