package com.quickcommerce.order.repository;

import com.quickcommerce.order.model.Order;
import com.quickcommerce.order.model.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {
    Optional<Order> findByPublicId(String publicId);

    Optional<Order> findByUserIdAndIdempotencyKey(long userId, String idempotencyKey);

    List<Order> findTop50ByUserIdOrderByCreatedAtDesc(long userId);

    List<Order> findTop100ByStatusAndReservedUntilBefore(OrderStatus status, Instant now);

    List<Order> findTop100ByStatusAndCreatedAtBefore(OrderStatus status, Instant cutoff);
}