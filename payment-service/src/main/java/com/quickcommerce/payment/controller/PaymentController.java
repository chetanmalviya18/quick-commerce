package com.quickcommerce.payment.controller;

import com.quickcommerce.payment.dto.requetsDto.CreatePaymentRequest;
import com.quickcommerce.payment.dto.responseDto.PaymentResponse;
import com.quickcommerce.payment.dto.responseDto.PaymentResult;
import com.quickcommerce.payment.service.PaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/**
 * Public HTTP API for payments (/api/v1/payments).
 * Lets logged-in customers create/view payments and admins view any order's payment.
 */
@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentController {
    private final PaymentService service;

    /** Starts a payment (or returns the existing one) for an order so the app can open Razorpay Checkout. */
    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<PaymentResponse> create(@AuthenticationPrincipal Jwt jwt,
                                                  @Valid @RequestBody CreatePaymentRequest request) {
        PaymentResult result = service.create(request.orderId(), userId(jwt));
        // 201 when newly created, 200 if the customer asked again for the same order.
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.payment());
    }

    /** Returns payment status for an order (customers see only their own; admins see any). */
    @GetMapping("/order/{orderId}")
    @PreAuthorize("hasAnyRole('CUSTOMER','ADMIN')")
    public ResponseEntity<PaymentResponse> get(@AuthenticationPrincipal Jwt jwt, Authentication authentication,
                               @PathVariable String orderId) {
        return ResponseEntity.ok(service.getForOrder(orderId, userId(jwt), isAdmin(authentication)));
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }

    private static boolean isAdmin(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"));
    }
}
