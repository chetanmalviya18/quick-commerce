package com.quickcommerce.payment.outbox;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.quickcommerce.payment.model.OutboxEvent;
import com.quickcommerce.payment.model.OutboxStatus;
import com.quickcommerce.payment.repository.OutboxRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

class OutboxPublisherTest {
    private final OutboxRepository outbox = mock(OutboxRepository.class);
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final Instant now = Instant.parse("2026-11-30T10:00:00Z");
    private final OutboxPublisher publisher =
            new OutboxPublisher(outbox, kafka, Clock.fixed(now, ZoneOffset.UTC));

    private OutboxEvent event(String key) {
        return new OutboxEvent("payment-confirmed", key, "{}", now);
    }

    @Test
    void publishesPendingEventsInOrderAndMarksThemSent() {
        OutboxEvent first = event("o-1");
        OutboxEvent second = event("o-2");
        when(outbox.findTop50ByStatusOrderByIdAsc(OutboxStatus.PENDING)).thenReturn(List.of(first, second));
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.<SendResult<String, String>>completedFuture(null));

        publisher.publishPending();

        InOrder order = inOrder(kafka);
        order.verify(kafka).send("payment-confirmed", "o-1", "{}");
        order.verify(kafka).send("payment-confirmed", "o-2", "{}");
        assertEquals(OutboxStatus.SENT, first.getStatus());
        assertEquals(OutboxStatus.SENT, second.getStatus());
        verify(outbox, times(2)).save(any(OutboxEvent.class));
    }

    @Test
    void aFailureKeepsTheEventPendingAndStopsTheBatchSoOrderIsKept() {
        OutboxEvent first = event("o-1");
        OutboxEvent second = event("o-2");
        when(outbox.findTop50ByStatusOrderByIdAsc(OutboxStatus.PENDING)).thenReturn(List.of(first, second));
        CompletableFuture<SendResult<String, String>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new RuntimeException("broker down"));
        when(kafka.send(eq("payment-confirmed"), eq("o-1"), anyString())).thenReturn(failed);

        publisher.publishPending();

        assertEquals(OutboxStatus.PENDING, first.getStatus());
        assertEquals(1, first.getAttempts());
        verify(kafka, never()).send(eq("payment-confirmed"), eq("o-2"), anyString());
    }

    @Test
    void doesNothingWhenNothingIsPending() {
        when(outbox.findTop50ByStatusOrderByIdAsc(OutboxStatus.PENDING)).thenReturn(List.of());

        publisher.publishPending();

        verifyNoInteractions(kafka);
    }
}