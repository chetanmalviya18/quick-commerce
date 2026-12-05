package com.quickcommerce.payment.exception;

public class InvalidWebhookException extends RuntimeException{
    public InvalidWebhookException() {
        super("Invalid webhook");
    }
}
