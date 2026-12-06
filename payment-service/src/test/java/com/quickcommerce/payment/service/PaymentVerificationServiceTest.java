package com.quickcommerce.payment.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.quickcommerce.payment.config.RazorpayProperties;
import com.quickcommerce.payment.dto.requetsDto.VerifyPaymentRequest;
import com.quickcommerce.payment.dto.responseDto.PaymentResponse;
import com.quickcommerce.payment.event.SettlementResult;
import com.quickcommerce.payment.exception.InvalidSignatureException;
import com.quickcommerce.payment.exception.PaymentNotFoundException;
import com.quickcommerce.payment.model.Payment;
import com.quickcommerce.payment.provider.SignatureVerifier;
import com.quickcommerce.payment.repository.PaymentRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PaymentVerificationServiceTest {
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final SignatureVerifier signatures = mock(SignatureVerifier.class);
    private final PaymentSettlementService settlement = mock(PaymentSettlementService.class);
    private final RazorpayProperties props =
            new RazorpayProperties("https://api.razorpay.com/v1", "rzp_test_key", "secret", "hook");
    private final PaymentVerificationService service =
            new PaymentVerificationService(payments, signatures, settlement, props);
    private final VerifyPaymentRequest request = new VerifyPaymentRequest("order_AAA", "pay_1", "sig");

    private void paymentOwnedBy(long userId) {
        Payment payment = new Payment("o-1", userId, 15500, "order_AAA", Instant.parse("2026-12-02T10:00:00Z"));
        when(payments.findByRazorpayOrderId("order_AAA")).thenReturn(Optional.of(payment));
    }

    @Test
    void aValidSignatureConfirmsThePayment() {
        paymentOwnedBy(5L);
        when(signatures.isValidCheckoutSignature("order_AAA", "pay_1", "sig")).thenReturn(true);
        when(settlement.markCaptured("order_AAA", "pay_1", null)).thenReturn(SettlementResult.CAPTURED);

        PaymentResponse response = service.verify(request, 5L);

        verify(settlement).markCaptured("order_AAA", "pay_1", null);
        assertEquals("order_AAA", response.razorpayOrderId());
        assertEquals("rzp_test_key", response.razorpayKeyId());
    }

    @Test
    void aBadSignatureIsRefusedAndNothingChanges() {
        paymentOwnedBy(5L);
        when(signatures.isValidCheckoutSignature("order_AAA", "pay_1", "sig")).thenReturn(false);

        assertThrows(InvalidSignatureException.class, () -> service.verify(request, 5L));
        verifyNoInteractions(settlement);
    }

    @Test
    void anotherCustomersPaymentLooksLikeItDoesNotExist() {
        paymentOwnedBy(6L);

        assertThrows(PaymentNotFoundException.class, () -> service.verify(request, 5L));
        verifyNoInteractions(signatures, settlement);
    }

    @Test
    void anUnknownRazorpayOrderIsNotFound() {
        when(payments.findByRazorpayOrderId("order_AAA")).thenReturn(Optional.empty());

        assertThrows(PaymentNotFoundException.class, () -> service.verify(request, 5L));
    }

    @Test
    void aRepeatedConfirmationIsHarmless() {
        paymentOwnedBy(5L);
        when(signatures.isValidCheckoutSignature("order_AAA", "pay_1", "sig")).thenReturn(true);
        when(settlement.markCaptured("order_AAA", "pay_1", null)).thenReturn(SettlementResult.ALREADY_DONE);

        assertDoesNotThrow(() -> service.verify(request, 5L));
    }
}