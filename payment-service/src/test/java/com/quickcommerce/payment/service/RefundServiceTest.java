package com.quickcommerce.payment.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.quickcommerce.payment.config.RazorpayProperties;
import com.quickcommerce.payment.dto.responseDto.PaymentResponse;
import com.quickcommerce.payment.exception.PaymentNotFoundException;
import com.quickcommerce.payment.exception.PaymentNotRefundableException;
import com.quickcommerce.payment.exception.PaymentProviderException;
import com.quickcommerce.payment.model.Payment;
import com.quickcommerce.payment.model.PaymentStatus;
import com.quickcommerce.payment.provider.RazorpayGateway;
import com.quickcommerce.payment.repository.PaymentRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RefundServiceTest {
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final RazorpayGateway razorpay = mock(RazorpayGateway.class);
    private final RazorpayProperties props =
            new RazorpayProperties("https://api.razorpay.com/v1", "rzp_test_key", "secret", "hook");
    private final Instant now = Instant.parse("2026-12-02T10:00:00Z");
    private final RefundService service = new RefundService(payments, razorpay, props, Clock.fixed(now, ZoneOffset.UTC));

    private Payment stored(boolean captured) {
        Payment payment = new Payment("o-1", 5L, 15500, "order_AAA", now);
        if (captured) {
            payment.markCaptured("pay_1", now);
        }
        when(payments.findByOrderId("o-1")).thenReturn(Optional.of(payment));
        return payment;
    }

    @Test
    void refundsTheFullAmountOfACapturedPayment() {
        Payment payment = stored(true);
        when(razorpay.refund(eq("pay_1"), eq(15500L), anyString())).thenReturn("rfnd_1");

        PaymentResponse response = service.refund("o-1");

        assertEquals("REFUNDED", response.status());
        assertEquals("rfnd_1", payment.getRazorpayRefundId());
        verify(payments).save(payment);
    }

    @Test
    void refundingTwiceDoesNotAskRazorpayAgain() {
        Payment payment = stored(true);
        payment.markRefunded("rfnd_1", now);

        assertEquals("REFUNDED", service.refund("o-1").status());
        verify(razorpay, never()).refund(any(), anyLong(), any());
    }

    @Test
    void aPaymentThatWasNeverCapturedCannotBeRefunded() {
        stored(false);
        assertThrows(PaymentNotRefundableException.class, () -> service.refund("o-1"));
    }

    @Test
    void anUnknownOrderIsNotFound() {
        when(payments.findByOrderId("nope")).thenReturn(Optional.empty());
        assertThrows(PaymentNotFoundException.class, () -> service.refund("nope"));
    }

    @Test
    void aRazorpayFailureLeavesThePaymentCaptured() {
        Payment payment = stored(true);
        when(razorpay.refund(any(), anyLong(), any())).thenThrow(new PaymentProviderException());

        assertThrows(PaymentProviderException.class, () -> service.refund("o-1"));
        assertEquals(PaymentStatus.CAPTURED, payment.getStatus());
        verify(payments, never()).save(any());
    }
}