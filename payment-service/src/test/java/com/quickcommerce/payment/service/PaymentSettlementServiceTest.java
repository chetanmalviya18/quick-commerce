package com.quickcommerce.payment.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.quickcommerce.payment.event.SettlementResult;
import com.quickcommerce.payment.model.Payment;
import com.quickcommerce.payment.model.PaymentStatus;
import com.quickcommerce.payment.outbox.OutboxService;
import com.quickcommerce.payment.repository.PaymentRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PaymentSettlementServiceTest {
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final Instant now = Instant.parse("2026-12-02T10:00:00Z");
    private final PaymentSettlementService service = new PaymentSettlementService(
            payments, outbox, new ObjectMapper(), Clock.fixed(now, ZoneOffset.UTC));

    private Payment openPayment() {
        Payment payment = new Payment("o-1", 5L, 15500, "order_AAA", now);
        when(payments.findByRazorpayOrderId("order_AAA")).thenReturn(Optional.of(payment));
        return payment;
    }

    @Test
    void capturingMarksThePaymentAndQueuesOneConfirmedEvent() throws Exception {
        Payment payment = openPayment();

        SettlementResult result = service.markCaptured("order_AAA", "pay_1", 15500L);

        assertEquals(SettlementResult.CAPTURED, result);
        assertEquals(PaymentStatus.CAPTURED, payment.getStatus());
        assertEquals("pay_1", payment.getRazorpayPaymentId());
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(outbox).enqueue(eq("payment-confirmed"), eq("o-1"), payload.capture());
        JsonNode json = new ObjectMapper().readTree(payload.getValue());
        assertEquals("o-1", json.get("orderId").asText());
        assertEquals("pay_1", json.get("razorpayPaymentId").asText());
        assertEquals(15500, json.get("amountPaise").asLong());
        assertFalse(json.get("eventId").asText().isBlank());
    }

    @Test
    void aSecondConfirmationDoesNothing() {
        Payment payment = openPayment();
        payment.markCaptured("pay_1", now);

        assertEquals(SettlementResult.ALREADY_DONE, service.markCaptured("order_AAA", "pay_1", 15500L));
        verify(outbox, never()).enqueue(anyString(), anyString(), anyString());
    }

    @Test
    void anUnknownRazorpayOrderIsReported() {
        when(payments.findByRazorpayOrderId("order_ZZZ")).thenReturn(Optional.empty());

        assertEquals(SettlementResult.UNKNOWN_PAYMENT, service.markCaptured("order_ZZZ", "pay_1", 15500L));
        verify(outbox, never()).enqueue(anyString(), anyString(), anyString());
    }

    @Test
    void aWrongAmountIsNeverConfirmed() {
        Payment payment = openPayment();

        assertEquals(SettlementResult.AMOUNT_MISMATCH, service.markCaptured("order_AAA", "pay_1", 100L));
        assertEquals(PaymentStatus.CREATED, payment.getStatus());
        verify(outbox, never()).enqueue(anyString(), anyString(), anyString());
    }

    @Test
    void aMissingAmountSkipsTheAmountCheckBecauseTheStoredAmountIsUsed() {
        openPayment();
        assertEquals(SettlementResult.CAPTURED, service.markCaptured("order_AAA", "pay_1", null));
    }

    @Test
    void aFailedAttemptKeepsThePaymentOpenAndQueuesAFailedEvent() throws Exception {
        Payment payment = openPayment();

        SettlementResult result = service.recordFailure("order_AAA", "pay_9", "Card declined");

        assertEquals(SettlementResult.FAILURE_RECORDED, result);
        assertEquals(PaymentStatus.CREATED, payment.getStatus());
        assertEquals("Card declined", payment.getLastFailureReason());
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(outbox).enqueue(eq("payment-failed"), eq("o-1"), payload.capture());
        JsonNode json = new ObjectMapper().readTree(payload.getValue());
        assertEquals("Card declined", json.get("reason").asText());
        assertEquals("pay_9", json.get("razorpayPaymentId").asText());
    }

    @Test
    void aFailureAfterTheMoneyWasCapturedIsIgnored() {
        Payment payment = openPayment();
        payment.markCaptured("pay_1", now);

        assertEquals(SettlementResult.ALREADY_DONE, service.recordFailure("order_AAA", "pay_9", "late failure"));
        verify(outbox, never()).enqueue(anyString(), anyString(), anyString());
    }

    @Test
    void aFailureForAnUnknownOrderIsReported() {
        when(payments.findByRazorpayOrderId("order_ZZZ")).thenReturn(Optional.empty());
        assertEquals(SettlementResult.UNKNOWN_PAYMENT, service.recordFailure("order_ZZZ", "pay_9", "x"));
    }

    @Test
    void aVeryLongFailureReasonIsShortenedSoTheEventStaysSmall() {
        Payment payment = openPayment();

        service.recordFailure("order_AAA", "pay_9", "x".repeat(500));

        assertTrue(payment.getLastFailureReason().length() <= 200);
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(outbox).enqueue(eq("payment-failed"), eq("o-1"), payload.capture());
        assertTrue(payload.getValue().length() < 1000);
    }
}