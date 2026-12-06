package com.quickcommerce.payment.controller;

import com.quickcommerce.payment.dto.responseDto.PaymentResponse;
import com.quickcommerce.payment.service.RefundService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Refund endpoint (/api/v1/payments/order/{orderId}/refund).
 * Restricted to ADMIN (manual support refunds) and SERVICE (automated Saga/order-cancellation refunds from order-service).
 */
@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','SERVICE')")
public class RefundController {
    private final RefundService refundService;

    /** Refunds the full captured payment for an order through Razorpay (safe to retry if already refunded). */
    @PostMapping("/order/{orderId}/refund")
    public ResponseEntity<PaymentResponse> refund(@PathVariable String orderId) {
        return ResponseEntity.ok(refundService.refund(orderId));
    }

}
