package com.quickcommerce.order.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "orders", uniqueConstraints = {
        @UniqueConstraint(name = "uk_orders_user_key", columnNames = {"user_id", "idempotency_key"})
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "public_id", nullable = false, unique = true, length = 36)
    private String publicId;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrderStatus status;

    @Column(name = "subtotal_paise", nullable = false)
    private long subtotalPaise;

    @Column(name = "delivery_fee_paise", nullable = false)
    private long deliveryFeePaise;

    @Column(name = "total_paise", nullable = false)
    private long totalPaise;

    @Column(name = "address_line", nullable = false)
    private String addressLine;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "reserved_until")
    private Instant reservedUntil;

    @Column(name = "cancel_reason", length = 50)
    private String cancelReason;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "order_items", joinColumns = @JoinColumn(name = "order_id"))
    private List<OrderItem> items = new ArrayList<>();

    public Order(long userId, String idempotencyKey, String requestHash, List<OrderItem> items,
                 long deliveryFeePaise, String addressLine, double latitude, double longitude, Instant now) {
        this.publicId = UUID.randomUUID().toString();
        this.userId = userId;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.items = new ArrayList<>(items);
        this.subtotalPaise = items.stream().mapToLong(OrderItem::lineTotalPaise).sum();
        this.deliveryFeePaise = deliveryFeePaise;
        this.totalPaise = this.subtotalPaise + deliveryFeePaise;
        this.addressLine = addressLine;
        this.latitude = latitude;
        this.longitude = longitude;
        this.status = OrderStatus.CREATED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void markStockReserved(Instant reservedUntil, Instant now) {
        this.status = OrderStatus.STOCK_RESERVED;
        this.reservedUntil = reservedUntil;
        this.updatedAt = now;
    }

    public void reject(Instant now) {
        this.status = OrderStatus.REJECTED;
        this.cancelReason = "INSUFFICIENT_STOCK";
        this.updatedAt = now;
    }

    public void cancel(String reason, Instant now) {
        this.status = OrderStatus.CANCELLED;
        this.cancelReason = reason;
        this.updatedAt = now;
    }

    public void markPaid(Instant now) {
        this.status = OrderStatus.PAID;
        this.updatedAt = now;
    }
}
