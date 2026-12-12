package com.quickcommerce.order.repository;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.quickcommerce.order.model.ProcessedEvent;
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
class ProcessedEventRepositoryTest {
    @Autowired ProcessedEventRepository processed;

    @Test
    void remembersAnEventId() {
        processed.save(new ProcessedEvent("evt-1", "payment-confirmed", Instant.parse("2026-12-12T10:00:00Z")));

        assertTrue(processed.existsById("evt-1"));
        assertFalse(processed.existsById("evt-2"));
    }
}
