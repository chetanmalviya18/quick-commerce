package com.quickcommerce.payment.exception;

public class PaymentProviderException extends RuntimeException{
    public  PaymentProviderException(){
        super("Payment provider error");
    }
}
