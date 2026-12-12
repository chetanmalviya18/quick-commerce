package com.quickcommerce.order.repository;

import com.quickcommerce.order.model.Order;
import com.quickcommerce.order.model.OrderItem;
import com.quickcommerce.order.model.OrderStatus;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false"
})
class OrderRepositoryTest {
    @Autowired OrderRepository orders;

    private final Instant now = Instant.parse("2026-11-27T10:00:00Z");

    private Order order(long userId, String key, Instant createdAt) {
        return new Order(userId, key, "hash-" + key, List.of(new OrderItem(10L, "MILK-1L", "Milk 1L", 2, 6500)),
                2500, "12 MG Road", 24.5854, 73.7125, createdAt);
    }

    @Test
    void calculatesTheTotalsAndFindsAnOrderByPublicId() {
        Order saved = orders.save(order(5L, "k1", now));

        Order found = orders.findByPublicId(saved.getPublicId()).orElseThrow();

        assertEquals(13000, found.getSubtotalPaise());
        assertEquals(15500, found.getTotalPaise());
        assertEquals(1, found.getItems().size());
    }

    @Test
    void findsAnOrderByUserAndIdempotencyKey() {
        orders.save(order(5L, "k1", now));

        assertTrue(orders.findByUserIdAndIdempotencyKey(5L, "k1").isPresent());
        assertTrue(orders.findByUserIdAndIdempotencyKey(6L, "k1").isEmpty());
    }

    @Test
    void theSameKeyIsAllowedForDifferentUsersButNotTwiceForOneUser() {
        orders.saveAndFlush(order(5L, "k1", now));
        orders.saveAndFlush(order(6L, "k1", now));

        assertThrows(DataIntegrityViolationException.class, () -> orders.saveAndFlush(order(5L, "k1", now)));
    }

    @Test
    void listsAUsersOrdersNewestFirst() {
        orders.save(order(5L, "old", now.minus(2, ChronoUnit.HOURS)));
        orders.save(order(5L, "new", now));
        orders.save(order(6L, "other", now));

        List<Order> mine = orders.findTop50ByUserIdOrderByCreatedAtDesc(5L);

        assertEquals(2, mine.size());
        assertEquals("new", mine.get(0).getIdempotencyKey());
    }

    @Test
    void findsOverdueUnpaidAndStaleCreatedOrders() {
        Order overdue = order(5L, "overdue", now.minus(20, ChronoUnit.MINUTES));
        overdue.markStockReserved(now.minus(5, ChronoUnit.MINUTES), now);
        Order stillValid = order(5L, "valid", now);
        stillValid.markStockReserved(now.plus(5, ChronoUnit.MINUTES), now);
        Order stale = order(5L, "stale", now.minus(10, ChronoUnit.MINUTES));
        orders.saveAll(List.of(overdue, stillValid, stale));

        List<Order> unpaid = orders.findTop100ByStatusAndReservedUntilBefore(OrderStatus.STOCK_RESERVED, now);
        List<Order> stuck = orders.findTop100ByStatusAndCreatedAtBefore(OrderStatus.CREATED,
                now.minus(2, ChronoUnit.MINUTES));

        assertEquals(1, unpaid.size());
        assertEquals("overdue", unpaid.get(0).getIdempotencyKey());
        assertEquals(1, stuck.size());
        assertEquals("stale", stuck.get(0).getIdempotencyKey());
    }

    @Test
    void aPaidOrderIsNotPickedUpByTheTimeoutQuery() {
        Order paid = order(5L, "paid", now.minus(20, ChronoUnit.MINUTES));
        paid.markStockReserved(now.minus(5, ChronoUnit.MINUTES), now);
        paid.markPaid(now);
        orders.save(paid);

        assertEquals(OrderStatus.PAID, orders.findByPublicId(paid.getPublicId()).orElseThrow().getStatus());
        assertTrue(orders.findTop100ByStatusAndReservedUntilBefore(OrderStatus.STOCK_RESERVED, now).isEmpty());
    }
}
