package com.quickcommerce.payment.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.quickcommerce.payment.event.SettlementResult;
import com.quickcommerce.payment.exception.InvalidSignatureException;
import com.quickcommerce.payment.exception.InvalidWebhookException;
import com.quickcommerce.payment.model.ProcessedWebhookEvent;
import com.quickcommerce.payment.provider.SignatureVerifier;
import com.quickcommerce.payment.repository.ProcessedWebhookEventRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WebhookServiceTest {
    private final SignatureVerifier signatures = mock(SignatureVerifier.class);
    private final ProcessedWebhookEventRepository processed = mock(ProcessedWebhookEventRepository.class);
    private final PaymentSettlementService settlement = mock(PaymentSettlementService.class);
    private final Instant now = Instant.parse("2026-12-02T10:00:00Z");
    private final WebhookService service = new WebhookService(
            signatures, processed, settlement, new ObjectMapper(), Clock.fixed(now, ZoneOffset.UTC));

    @BeforeEach
    void theSignatureIsValidUnlessATestSaysOtherwise() {
        when(signatures.isValidWebhookSignature(any(), any())).thenReturn(true);
    }

    private byte[] event(String type) {
        return """
                {"event":"%s","payload":{"payment":{"entity":{"id":"pay_1","order_id":"order_AAA","amount":15500,"error_description":"Card declined"}}}}
                """.formatted(type).strip().getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void aBadSignatureIsRefusedBeforeAnythingElseHappens() {
        when(signatures.isValidWebhookSignature(any(), any())).thenReturn(false);

        assertThrows(InvalidSignatureException.class, () -> service.handle(event("payment.captured"), "bad", "evt-1"));
        verifyNoInteractions(settlement);
        verify(processed, never()).save(any());
    }

    @Test
    void aMissingEventIdIsRefused() {
        assertThrows(InvalidWebhookException.class, () -> service.handle(event("payment.captured"), "sig", " "));
    }

    @Test
    void aRepeatedEventIsAcknowledgedWithoutProcessingItAgain() {
        when(processed.existsById("evt-1")).thenReturn(true);

        assertEquals(WebhookOutcome.DUPLICATE, service.handle(event("payment.captured"), "sig", "evt-1"));
        verifyNoInteractions(settlement);
    }

    @Test
    void aCapturedEventConfirmsThePaymentAndIsRemembered() {
        when(settlement.markCaptured("order_AAA", "pay_1", 15500L)).thenReturn(SettlementResult.CAPTURED);

        assertEquals(WebhookOutcome.PROCESSED, service.handle(event("payment.captured"), "sig", "evt-1"));
        verify(processed).save(any(ProcessedWebhookEvent.class));
    }

    @Test
    void aFailedEventRecordsTheFailureAndIsRemembered() {
        when(settlement.recordFailure("order_AAA", "pay_1", "Card declined"))
                .thenReturn(SettlementResult.FAILURE_RECORDED);

        assertEquals(WebhookOutcome.PROCESSED, service.handle(event("payment.failed"), "sig", "evt-2"));
        verify(processed).save(any(ProcessedWebhookEvent.class));
    }

    @Test
    void otherEventTypesAreIgnoredButRemembered() {
        assertEquals(WebhookOutcome.IGNORED, service.handle(event("order.paid"), "sig", "evt-3"));
        verifyNoInteractions(settlement);
        verify(processed).save(any(ProcessedWebhookEvent.class));
    }

    @Test
    void aConfirmationForAnUnknownPaymentIsIgnored() {
        when(settlement.markCaptured("order_AAA", "pay_1", 15500L)).thenReturn(SettlementResult.UNKNOWN_PAYMENT);

        assertEquals(WebhookOutcome.IGNORED, service.handle(event("payment.captured"), "sig", "evt-4"));
    }

    @Test
    void aConfirmationForAnAlreadyPaidPaymentIsIgnored() {
        when(settlement.markCaptured("order_AAA", "pay_1", 15500L)).thenReturn(SettlementResult.ALREADY_DONE);

        assertEquals(WebhookOutcome.IGNORED, service.handle(event("payment.captured"), "sig", "evt-5"));
    }

    @Test
    void unreadableInputIsRefusedAndNotRemembered() {
        byte[] garbage = "not json".getBytes(StandardCharsets.UTF_8);

        assertThrows(InvalidWebhookException.class, () -> service.handle(garbage, "sig", "evt-6"));
        verify(processed, never()).save(any());
    }
}