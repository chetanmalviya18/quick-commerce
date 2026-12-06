package com.quickcommerce.payment.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * Stores every Razorpay X-Razorpay-Event-Id we have already handled so duplicate webhook retries are ignored.
 */
@Entity
@Table(name = "processed_webhook_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProcessedWebhookEvent {
    @Id
    @Column(name = "event_id", length = 64)
    private String eventId;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    public ProcessedWebhookEvent(String eventId, Instant receivedAt) {
        this.eventId = eventId;
        this.receivedAt = receivedAt;
    }
}
