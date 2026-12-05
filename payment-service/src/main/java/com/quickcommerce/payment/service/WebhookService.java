package com.quickcommerce.payment.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.quickcommerce.payment.event.SettlementResult;
import com.quickcommerce.payment.exception.InvalidSignatureException;
import com.quickcommerce.payment.exception.InvalidWebhookException;
import com.quickcommerce.payment.model.ProcessedWebhookEvent;
import com.quickcommerce.payment.provider.SignatureVerifier;
import com.quickcommerce.payment.repository.ProcessedWebhookEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.Clock;

@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookService {
    private final SignatureVerifier signatureVerifier;
    private final ProcessedWebhookEventRepository processedWebhookEventRepository;
    private final PaymentSettlementService paymentSettlementService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Transactional
    public WebhookOutcome handle(byte[] body, String signature, String eventId) {
        if(!signatureVerifier.isValidWebhookSignature(body, signature)) {
            log.warn("Webhook refused: invalid signature");
            throw new InvalidSignatureException();
        }
        if (eventId == null || eventId.isBlank()) {
            throw new InvalidWebhookException();
        }
        if (processedWebhookEventRepository.existsById(eventId)) {
            log.info("Duplicate webhook event {} acknowledged", eventId);
            return WebhookOutcome.DUPLICATE;
        }

        JsonNode event = parse(body);
        WebhookOutcome outcome = switch (event.path("event").asText("")) {
            case "payment.captured" -> capture(event);
            case "payment.failed" -> fail(event);
            default -> WebhookOutcome.IGNORED;
        };
        processedWebhookEventRepository.save(new ProcessedWebhookEvent(eventId, clock.instant()));
        return outcome;
    }

    private WebhookOutcome capture(JsonNode event) {
        JsonNode payment = event.path("payload").path("payment").path("entity");
        String razorpayOrderId = payment.path("order_id").asText("");
        String razorpayPaymentId = payment.path("id").asText("");
        if (razorpayOrderId.isBlank() || razorpayPaymentId.isBlank()) {
            return WebhookOutcome.IGNORED;
        }
        Long amount = payment.hasNonNull("amount") ? payment.get("amount").asLong() : null;
        SettlementResult result = paymentSettlementService.markCaptured(razorpayOrderId, razorpayPaymentId, amount);
        return result == SettlementResult.CAPTURED ? WebhookOutcome.PROCESSED : WebhookOutcome.IGNORED;
    }

    private WebhookOutcome fail(JsonNode event) {
        JsonNode payment = event.path("payload").path("payment").path("entity");
        String razorpayOrderId = payment.path("order_id").asText("");
        String razorpayPaymentId = payment.path("id").asText("");
        if (razorpayOrderId.isBlank()) {
            return WebhookOutcome.IGNORED;
        }
        String reason = payment.path("error_description").asText("Payment failed");
        SettlementResult result = paymentSettlementService.recordFailure(razorpayOrderId, razorpayPaymentId, reason);
        return result == SettlementResult.FAILURE_RECORDED ? WebhookOutcome.PROCESSED : WebhookOutcome.IGNORED;
    }

    private JsonNode parse(byte[] body) {
        try {
            JsonNode node = objectMapper.readTree(body);
            if (node == null || !node.isObject()) {
                throw new InvalidWebhookException();
            }
            return node;
        } catch (IOException e) {
            throw new InvalidWebhookException();
        }
    }
}
