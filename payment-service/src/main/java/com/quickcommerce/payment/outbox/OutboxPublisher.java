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

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxPublisher {
    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${app.outbox.interval-ms:1000}")
    public void publishPending() {
        for (OutboxEvent event : outbox.findTop50ByStatusOrderByIdAsc(OutboxStatus.PENDING)) {
            try {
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
