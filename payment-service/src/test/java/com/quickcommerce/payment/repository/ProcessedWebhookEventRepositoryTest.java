package com.quickcommerce.payment.repository;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.quickcommerce.payment.model.ProcessedWebhookEvent;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false"
})
class ProcessedWebhookEventRepositoryTest {
    @Autowired ProcessedWebhookEventRepository processed;

    @Test
    void remembersAnEventId() {
        processed.save(new ProcessedWebhookEvent("evt_1", Instant.parse("2026-12-02T10:00:00Z")));

        assertTrue(processed.existsById("evt_1"));
        assertFalse(processed.existsById("evt_2"));
    }
}