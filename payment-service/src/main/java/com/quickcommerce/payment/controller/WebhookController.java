package com.quickcommerce.payment.controller;


import com.quickcommerce.payment.service.WebhookOutcome;
import com.quickcommerce.payment.service.WebhookService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Open to the internet. The signature in the request is the only credential.
 * Receives background payment updates directly from Razorpay's servers.
 */
@RestController
@RequestMapping("/api/v1/payments/webhook")
@RequiredArgsConstructor
public class WebhookController {
    private final WebhookService webhookService;

    @PostMapping("/razorpay")
    public ResponseEntity<Map<String, String>> receive(
            // Read the exact raw bytes (not a parsed DTO) so the HMAC signature matches byte-for-byte.
            @RequestBody byte[] body,
            // required = false so a missing signature goes to WebhookService and returns 401 (not Spring's 400).
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventId
    ) {
        WebhookOutcome webhookOutcome = webhookService.handle(body, signature, eventId);
        // Always answer 200 OK for valid webhooks (processed, duplicate, or ignored) so Razorpay stops retrying.
        return ResponseEntity.ok(Map.of("status", webhookOutcome.name().toLowerCase()));
    }
}
