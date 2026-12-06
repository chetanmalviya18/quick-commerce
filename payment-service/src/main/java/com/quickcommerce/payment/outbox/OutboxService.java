package com.quickcommerce.payment.outbox;

import com.quickcommerce.payment.model.OutboxEvent;
import com.quickcommerce.payment.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Saves outgoing Kafka events into the local outbox_events table instead of sending directly to Kafka.
 * This ensures payment updates and events succeed or roll back together in one database transaction.
 */
@Service
@RequiredArgsConstructor
public class OutboxService {
    private final OutboxRepository outbox;
    private final Clock clock;

    /** Must be called inside the transaction that changes the payment. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(String topic, String key, String payload) {
        outbox.save(new OutboxEvent(topic, key, payload, clock.instant()));
    }
}
