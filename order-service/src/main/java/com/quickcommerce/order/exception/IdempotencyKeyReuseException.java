package com.quickcommerce.order.exception;

public class IdempotencyKeyReuseException extends RuntimeException {
    public IdempotencyKeyReuseException() {
        super("Idempotency key was already used with a different request");
    }
}
