package com.quickcommerce.payment.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.quickcommerce.payment.config.KafkaTopics;
import com.quickcommerce.payment.event.PaymentConfirmedEvent;
import com.quickcommerce.payment.event.PaymentFailedEvent;
import com.quickcommerce.payment.event.SettlementResult;
import com.quickcommerce.payment.model.Payment;
import com.quickcommerce.payment.model.PaymentStatus;
import com.quickcommerce.payment.outbox.OutboxService;
import com.quickcommerce.payment.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

/**
 * Shared engine that marks payments as paid (CAPTURED) or records failed attempts.
 * Both PaymentVerificationService (app) and WebhookService (Razorpay) call this so updates
 * and Kafka outbox events happen safely in one place without sending duplicate events.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentSettlementService {
    private static final int MAX_REASON_LENGTH = 200;

    private final PaymentRepository paymentRepository;
    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    /** The amount may be null when the caller has no amount to compare (the customer's own confirmation). */
    @Transactional
    public SettlementResult markCaptured(String razorpayOrderId, String razorpayPaymentId, Long amountPaise) {
        Optional<Payment> found = paymentRepository.findByRazorpayOrderId(razorpayOrderId);
        if (found.isEmpty()) {
            log.warn("Payment confirmation for an unknown Razorpay order");
            return SettlementResult.UNKNOWN_PAYMENT;
        }

        Payment payment = found.get();
        // If already CAPTURED (or REFUNDED), ignore this second confirmation so we only emit one Kafka event.
        if (payment.getStatus() != PaymentStatus.CREATED) {
            return SettlementResult.ALREADY_DONE;
        }
        // Safety check for webhooks: never confirm if Razorpay reports a different amount than we saved.
        if(amountPaise != null && amountPaise != payment.getAmountPaise()) {
            log.error("Amount mismatch for order {}: expected {}, Razorpay reported {}",
                    payment.getOrderId(), payment.getAmountPaise(), amountPaise);
            return SettlementResult.AMOUNT_MISMATCH;
        }
        // Save payment status and outbox event in the same database transaction.
        payment.markCaptured(razorpayPaymentId, clock.instant());
        paymentRepository.save(payment);
        outboxService.enqueue(KafkaTopics.PAYMENT_CONFIRMED, payment.getOrderId(), json(
                new PaymentConfirmedEvent(
                        UUID.randomUUID().toString(), payment.getOrderId(), payment.getPublicId(),
                        razorpayPaymentId, payment.getAmountPaise(), clock.instant().toString()
                )
        ));
        log.info("Payment captured: order id={}", payment.getOrderId());
        return SettlementResult.CAPTURED;
    }

    /** Records why a payment attempt failed and queues a payment-failed event, leaving the payment open for retries. */
    @Transactional
    public SettlementResult recordFailure(String razorpayOrderId, String razorpayPaymentId, String reason) {
        Optional<Payment> found = paymentRepository.findByRazorpayOrderId(razorpayOrderId);
        if (found.isEmpty()) {
            log.warn("Payment failure for an unknown Razorpay order");
            return SettlementResult.UNKNOWN_PAYMENT;
        }
        Payment payment = found.get();
        // Do not record a late failure if the customer already succeeded earlier.
        if (payment.getStatus() != PaymentStatus.CREATED) {
            return SettlementResult.ALREADY_DONE;
        }
        String shortReason = reason.length() > MAX_REASON_LENGTH ? reason.substring(0, MAX_REASON_LENGTH) : reason;
        payment.recordFailure(shortReason, clock.instant());
        paymentRepository.save(payment);
        outboxService.enqueue(KafkaTopics.PAYMENT_FAILED, payment.getOrderId(), json(new PaymentFailedEvent(
                UUID.randomUUID().toString(), payment.getOrderId(), razorpayPaymentId,
                shortReason, clock.instant().toString())));
        log.info("Payment attempt failed: order id={}", payment.getOrderId());
        return SettlementResult.FAILURE_RECORDED;
    }

    private String json(Object event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
