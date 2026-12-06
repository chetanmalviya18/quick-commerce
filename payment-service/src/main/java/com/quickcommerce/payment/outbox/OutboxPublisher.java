package com.quickcommerce.payment.outbox;

import com.quickcommerce.payment.model.OutboxEvent;
import com.quickcommerce.payment.model.OutboxStatus;
import com.quickcommerce.payment.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.concurrent.TimeUnit;

/**
 * Background worker that reads unsent PENDING rows from outbox_events and publishes them to Kafka.
 * Keeps events in order and retries automatically if Kafka is temporarily down.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxPublisher {
    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final Clock clock;

    /** Polls every 1s (default) after the previous run finishes, sending up to 50 oldest PENDING events. */
    @Scheduled(fixedDelayString = "${app.outbox.interval-ms:1000}")
    public void publishPending() {
        for (OutboxEvent event : outbox.findTop50ByStatusOrderByIdAsc(OutboxStatus.PENDING)) {
            try {
                // Wait up to 5s for Kafka to confirm receipt before marking SENT.
                kafka.send(event.getTopic(), event.getEventKey(), event.getPayload()).get(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                event.recordFailedAttempt();
                outbox.save(event);
                log.warn("Could not publish outbox event {} (attempt {}): {}",
                        event.getId(), event.getAttempts(), e.getClass().getSimpleName());
                return; // do not skip ahead, so events stay in order
            }
            event.markSent(clock.instant());
            outbox.save(event);
        }
    }
}
