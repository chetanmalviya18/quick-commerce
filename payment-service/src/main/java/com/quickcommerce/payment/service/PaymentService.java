package com.quickcommerce.payment.service;

import com.quickcommerce.payment.client.OrderGateway;
import com.quickcommerce.payment.config.RazorpayProperties;
import com.quickcommerce.payment.dto.responseDto.OrderInfo;
import com.quickcommerce.payment.dto.responseDto.PaymentResponse;
import com.quickcommerce.payment.dto.responseDto.PaymentResult;
import com.quickcommerce.payment.exception.OrderNotPayableException;
import com.quickcommerce.payment.exception.PaymentNotFoundException;
import com.quickcommerce.payment.model.Payment;
import com.quickcommerce.payment.model.PaymentStatus;
import com.quickcommerce.payment.provider.RazorpayGateway;
import com.quickcommerce.payment.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Optional;
import java.util.Set;

/**
 * Handles creating and reading payments.
 * Guarantees at most one payment (and one Razorpay order) per orderId.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {
    private static final Set<String> PAYABLE_ORDER_STATES = Set.of("STOCK_RESERVED", "PAYMENT_PENDING");

    private final PaymentRepository payments;
    private final OrderGateway orders;
    private final RazorpayGateway razorpay;
    private final RazorpayProperties props;
    private final Clock clock;

    public PaymentResult create(String orderId, long userId) {
        // 1. Ask order-service for the order using the customer's token (checks ownership, status, and trusted price).
        OrderInfo order = orders.getOrder(orderId);
        boolean payableNow = PAYABLE_ORDER_STATES.contains(order.status());

        // 2. If a payment already exists for this order, return it instead of creating a duplicate.
        Optional<Payment> existing = payments.findByOrderId(orderId);
        if(existing.isPresent()) {
            Payment payment = existing.get();
            // Do not hand out an unpaid CREATED payment if the order was already cancelled or timed out.
            if(payment.getStatus() == PaymentStatus.CREATED && !payableNow) {
                throw new OrderNotPayableException();
            }
            return new PaymentResult(toResponse(payment), false);
        }
        if(!payableNow) {
            throw new OrderNotPayableException();
        }

        // 3. Create the Razorpay order using the server's trusted amount (never an amount from the client).
        String razorpayOrderId = razorpay.createOrder(order.totalPaise(), receipt(orderId), orderId);
        try {
            // 4. Save immediately so MySQL's unique constraint catches two simultaneous clicks on the same order.
            Payment saved = payments.saveAndFlush(
                    new Payment(orderId, userId, order.totalPaise(), razorpayOrderId, clock.instant()));
            log.info("Payment created: order id={}, razorpay order={}", orderId, razorpayOrderId);
            return new PaymentResult(toResponse(saved), true);
        } catch (DataIntegrityViolationException e) {
            // Another request created it first. Our Razorpay order stays unused, which is harmless.
            log.warn("Another request created the payment for order {} first", orderId);
            Payment winner = payments.findByOrderId(orderId).orElseThrow(() -> e);
            return new PaymentResult(toResponse(winner), false);
        }
    }

    /** Returns the payment if the caller is an admin or the customer who created it (otherwise 404). */
    public PaymentResponse getForOrder(String orderId, long userId, boolean admin) {
        Payment payment = payments.findByOrderId(orderId)
                .filter(p -> admin || p.getUserId() == userId)
                .orElseThrow(PaymentNotFoundException::new);
        return toResponse(payment);
    }

    /** Razorpay allows receipts of up to 40 characters. */
    private static String receipt(String orderId) {
        return orderId.length() <= 40 ? orderId : orderId.substring(0, 40);
    }

    private PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(payment.getPublicId(), payment.getOrderId(),
                payment.getStatus().name(), payment.getRazorpayOrderId(), payment.getAmountPaise(),
                payment.getCurrency(), props.keyId());
    }
}
