package com.quickcommerce.payment.service;

import com.quickcommerce.payment.config.RazorpayProperties;
import com.quickcommerce.payment.dto.responseDto.PaymentResponse;
import com.quickcommerce.payment.exception.PaymentNotFoundException;
import com.quickcommerce.payment.exception.PaymentNotRefundableException;
import com.quickcommerce.payment.model.Payment;
import com.quickcommerce.payment.model.PaymentStatus;
import com.quickcommerce.payment.provider.RazorpayGateway;
import com.quickcommerce.payment.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * Handles full refunds for captured payments through Razorpay (for ADMIN and internal SERVICE callers).
 * Safe to call twice: repeating a refund for an already-refunded payment returns it without refunding again.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefundService {
    private final PaymentRepository paymentRepository;
    private final RazorpayGateway razorpayGateway;
    private final RazorpayProperties razorpayProperties;
    private final Clock clock;

    public PaymentResponse refund(String orderId) {
        // 1. Find the payment for this order (or throw 404 if none exists).
        Payment payment = paymentRepository.findByOrderId(orderId).orElseThrow(PaymentNotFoundException::new);

        // 2. If already refunded earlier, return the saved state right away (idempotent).
        if (payment.getStatus() == PaymentStatus.REFUNDED) {
            return PaymentResponse.from(payment, razorpayProperties.keyId());
        }

        // 3. Only paid (CAPTURED) payments can be refunded; unpaid CREATED payments cannot.
        if (payment.getStatus() != PaymentStatus.CAPTURED) {
            throw new PaymentNotRefundableException();
        }

        // 4. Ask Razorpay to refund the full amount (held outside @Transactional so no DB lock waits on HTTP).
        String refundId = razorpayGateway.refund(payment.getRazorpayPaymentId(), payment.getAmountPaise(),
                payment.getPublicId());

        // 5. Save the REFUNDED status and Razorpay refund ID, then return the updated payment.
        payment.markRefunded(refundId, clock.instant());
        paymentRepository.save(payment);
        log.info("Payment refunded: order id={}", orderId);
        return PaymentResponse.from(payment, razorpayProperties.keyId());
    }
}
