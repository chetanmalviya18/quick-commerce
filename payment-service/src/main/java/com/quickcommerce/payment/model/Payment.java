package com.quickcommerce.payment.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "public_id", nullable = false, unique = true, length = 36)
    private String publicId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "order_id", nullable = false, unique = true, length = 36)
    private String orderId;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "razorpay_order_id", nullable = false, unique = true, length = 64)
    private String razorpayOrderId;

    @Column(name = "razorpay_payment_id", length = 64)
    private String razorpayPaymentId;

    @Column(name = "razorpay_refund_id", length = 64)
    private String razorpayRefundId;

    @Column(name = "last_failure_reason")
    private String lastFailureReason;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Payment(String orderId, long userId, long amountPaise, String razorpayOrderId, Instant now) {
        this.publicId = UUID.randomUUID().toString();
        this.orderId = orderId;
        this.userId = userId;
        this.amountPaise = amountPaise;
        this.currency = "INR";
        this.status = PaymentStatus.CREATED;
        this.razorpayOrderId = razorpayOrderId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void markCaptured(String razorpayPaymentId, Instant now) {
        this.status = PaymentStatus.CAPTURED;
        this.razorpayPaymentId = razorpayPaymentId;
        this.lastFailureReason = null;
        this.updatedAt = now;
    }

    public void recordFailure(String reason, Instant now) {
        this.lastFailureReason = reason;
        this.updatedAt = now;
    }

    public void markRefunded(String razorpayRefundId, Instant now) {
        this.status = PaymentStatus.REFUNDED;
        this.razorpayRefundId = razorpayRefundId;
        this.updatedAt = now;
    }
}
