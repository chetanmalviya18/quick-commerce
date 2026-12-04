package com.quickcommerce.payment.exception;

public class InvalidSignatureException extends RuntimeException{
    public InvalidSignatureException() {
        super("Invalid signature");
    }
}
