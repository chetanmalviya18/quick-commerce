package com.quickcommerce.payment.repository;

import static org.junit.jupiter.api.Assertions.*;

import com.quickcommerce.payment.model.Payment;
import com.quickcommerce.payment.model.PaymentStatus;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false"
})
class PaymentRepositoryTest {
    @Autowired PaymentRepository payments;

    private final Instant now = Instant.parse("2026-11-30T10:00:00Z");

    private Payment payment(String orderId, String razorpayOrderId) {
        return new Payment(orderId, 5L, 15500, razorpayOrderId, now);
    }

    @Test
    void findsAPaymentByOrderIdAndByRazorpayOrderId() {
        payments.save(payment("order-1", "order_AAA"));

        Payment byOrder = payments.findByOrderId("order-1").orElseThrow();

        assertEquals(PaymentStatus.CREATED, byOrder.getStatus());
        assertEquals("INR", byOrder.getCurrency());
        assertTrue(payments.findByRazorpayOrderId("order_AAA").isPresent());
        assertTrue(payments.findByRazorpayOrderId("order_ZZZ").isEmpty());
    }

    @Test
    void anOrderCanHaveOnlyOnePayment() {
        payments.saveAndFlush(payment("order-1", "order_AAA"));
        assertThrows(DataIntegrityViolationException.class,
                () -> payments.saveAndFlush(payment("order-1", "order_BBB")));
    }

    @Test
    void aRazorpayOrderBelongsToOnlyOnePayment() {
        payments.saveAndFlush(payment("order-1", "order_AAA"));
        assertThrows(DataIntegrityViolationException.class,
                () -> payments.saveAndFlush(payment("order-2", "order_AAA")));
    }

    @Test
    void capturedFailedAndRefundedStatesAreStored() {
        Payment saved = payments.save(payment("order-1", "order_AAA"));

        saved.recordFailure("Card declined", now);
        payments.saveAndFlush(saved);
        assertEquals("Card declined", payments.findByOrderId("order-1").orElseThrow().getLastFailureReason());

        saved.markCaptured("pay_1", now);
        payments.saveAndFlush(saved);
        Payment captured = payments.findByOrderId("order-1").orElseThrow();
        assertEquals(PaymentStatus.CAPTURED, captured.getStatus());
        assertEquals("pay_1", captured.getRazorpayPaymentId());
        assertNull(captured.getLastFailureReason());

        saved.markRefunded("rfnd_1", now);
        payments.saveAndFlush(saved);
        assertEquals(PaymentStatus.REFUNDED, payments.findByOrderId("order-1").orElseThrow().getStatus());
    }
}