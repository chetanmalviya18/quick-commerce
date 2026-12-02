package com.quickcommerce.payment.outbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import com.quickcommerce.payment.model.OutboxEvent;
import com.quickcommerce.payment.model.OutboxStatus;
import com.quickcommerce.payment.repository.OutboxRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class OutboxServiceTest {
    private final OutboxRepository outbox = mock(OutboxRepository.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneOffset.UTC);
    private final OutboxService service = new OutboxService(outbox, clock);

    @Test
    void enqueueSavesAPendingEvent() {
        service.enqueue("payment-confirmed", "order-1", "{\"a\":1}");

        ArgumentCaptor<OutboxEvent> saved = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outbox).save(saved.capture());
        assertEquals("payment-confirmed", saved.getValue().getTopic());
        assertEquals("order-1", saved.getValue().getEventKey());
        assertEquals("{\"a\":1}", saved.getValue().getPayload());
        assertEquals(OutboxStatus.PENDING, saved.getValue().getStatus());
    }
}