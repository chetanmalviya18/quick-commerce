package com.quickcommerce.payment.repository;

import com.quickcommerce.payment.model.OutboxEvent;
import com.quickcommerce.payment.model.OutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OutboxRepository extends JpaRepository<OutboxEvent, Long> {
    List<OutboxEvent> findTop50ByStatusOrderByIdAsc(OutboxStatus status);
}
