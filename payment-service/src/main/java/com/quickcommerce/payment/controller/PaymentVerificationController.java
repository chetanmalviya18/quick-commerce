package com.quickcommerce.payment.controller;

import com.quickcommerce.payment.dto.requetsDto.VerifyPaymentRequest;
import com.quickcommerce.payment.dto.responseDto.PaymentResponse;
import com.quickcommerce.payment.service.PaymentVerificationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Customer-facing confirmation endpoint (/api/v1/payments/verify).
 * Called by the customer's app right after Razorpay Checkout finishes so the UI updates immediately.
 */
@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentVerificationController {
    private final PaymentVerificationService paymentVerificationService;

    /** Verifies Razorpay's checkout signature and marks the customer's payment as CAPTURED. */
    @PostMapping("/verify")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<PaymentResponse> verify(@AuthenticationPrincipal Jwt jwt,
                                                  @Valid @RequestBody VerifyPaymentRequest request) {
        // Pass the logged-in user's ID from the JWT so a customer can only verify their own payment.
        return ResponseEntity.ok(paymentVerificationService.verify(request, Long.parseLong(jwt.getSubject())));
    }
}
