package com.quickcommerce.payment.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.quickcommerce.payment.model.OutboxEvent;
import com.quickcommerce.payment.model.OutboxStatus;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false"
})
class OutboxRepositoryTest {
    @Autowired OutboxRepository outbox;

    private final Instant now = Instant.parse("2026-11-30T10:00:00Z");

    @Test
    void returnsPendingEventsOldestFirstAndSkipsSentOnes() {
        OutboxEvent first = outbox.save(new OutboxEvent("payment-confirmed", "o-1", "{}", now));
        OutboxEvent sent = outbox.save(new OutboxEvent("payment-confirmed", "o-2", "{}", now));
        sent.markSent(now);
        outbox.save(sent);
        OutboxEvent third = outbox.save(new OutboxEvent("payment-failed", "o-3", "{}", now));

        List<OutboxEvent> pending = outbox.findTop50ByStatusOrderByIdAsc(OutboxStatus.PENDING);

        assertEquals(2, pending.size());
        assertEquals(first.getId(), pending.get(0).getId());
        assertEquals(third.getId(), pending.get(1).getId());
    }
}