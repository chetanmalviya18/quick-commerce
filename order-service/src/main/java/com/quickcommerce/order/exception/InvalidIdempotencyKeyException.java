package com.quickcommerce.order.exception;

public class InvalidIdempotencyKeyException extends RuntimeException{
    public InvalidIdempotencyKeyException() {
        super("Idempotency-Key must be 1 to 64 characters");
    }
}
