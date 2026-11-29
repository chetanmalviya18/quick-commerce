package com.quickcommerce.order.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class OrderExpiryJob {
    private final OrderService service;
    private final int staleCreatedMinutes;

    public OrderExpiryJob(OrderService service,
                          @Value("${app.order.stale-created-minutes}") int staleCreatedMinutes) {
        this.service = service;
        this.staleCreatedMinutes = staleCreatedMinutes;
    }

    @Scheduled(fixedDelayString = "${app.order.sweep-interval-ms:30000}")
    public void run() {
        int cancelled = service.cancelOverdue(staleCreatedMinutes);
        if (cancelled > 0) {
            log.info("Cancelled {} overdue orders", cancelled);
        }
    }
}
