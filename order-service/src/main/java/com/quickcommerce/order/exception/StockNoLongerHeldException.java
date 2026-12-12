package com.quickcommerce.order.exception;

public class StockNoLongerHeldException extends RuntimeException {
    public StockNoLongerHeldException() {
        super("Stock is no longer held for this order");
    }
}
