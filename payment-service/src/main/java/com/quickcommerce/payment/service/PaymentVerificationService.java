package com.quickcommerce.payment.service;

import com.quickcommerce.payment.config.RazorpayProperties;
import com.quickcommerce.payment.dto.requetsDto.VerifyPaymentRequest;
import com.quickcommerce.payment.dto.responseDto.PaymentResponse;
import com.quickcommerce.payment.exception.InvalidSignatureException;
import com.quickcommerce.payment.exception.PaymentNotFoundException;
import com.quickcommerce.payment.model.Payment;
import com.quickcommerce.payment.provider.SignatureVerifier;
import com.quickcommerce.payment.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Handles payment confirmation from the customer's app right after they pay in Razorpay Checkout.
 * (This is the fast path; Razorpay's webhook acts as the backup if the customer closes the app.)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentVerificationService {
    private final PaymentRepository paymentRepository;
    private final SignatureVerifier signatureVerifier;
    private final PaymentSettlementService paymentSettlementService;
    private final RazorpayProperties razorpayProperties;

    public PaymentResponse verify(VerifyPaymentRequest request, long userId) {
        // 1. Find the payment and verify it belongs to the logged-in customer (otherwise pretend it doesn't exist).
        Payment payment = paymentRepository.findByRazorpayOrderId(request.razorpayOrderId())
                .filter(p -> p.getUserId() == userId)
                .orElseThrow(PaymentNotFoundException::new);

        // 2. Check Razorpay's signature so a user cannot send a fake "I paid" request.
        if(!signatureVerifier.isValidCheckoutSignature(request.razorpayOrderId(), request.razorpayPaymentId(),
                request.razorpaySignature())) {
            log.warn("Checkout confirmation refused: invalid signature, order id={}", payment.getOrderId());
            throw new InvalidSignatureException();
        }

        // 3. Mark the payment as CAPTURED and save the "payment-confirmed" outbox event in one transaction.
        //    If Razorpay's webhook already confirmed it first, markCaptured safely does nothing.
        // No amount to compare here: the stored payment already holds the amount Razorpay was asked to charge.
        paymentSettlementService.markCaptured(request.razorpayOrderId(), request.razorpayPaymentId(), null);

        // 4. Reload the updated payment from DB so the response sent to the app shows status = CAPTURED.
        Payment current = paymentRepository.findByRazorpayOrderId(request.razorpayOrderId()).orElse(payment);
        return PaymentResponse.from(current, razorpayProperties.keyId());
    }
}
