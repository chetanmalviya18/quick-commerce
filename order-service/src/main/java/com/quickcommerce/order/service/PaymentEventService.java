package com.quickcommerce.order.service;

import com.quickcommerce.order.client.InventoryGateway;
import com.quickcommerce.order.client.PaymentGateway;
import com.quickcommerce.order.event.EventOutcome;
import com.quickcommerce.order.event.PaymentConfirmedMessage;
import com.quickcommerce.order.event.PaymentFailedMessage;
import com.quickcommerce.order.exception.StockNoLongerHeldException;
import com.quickcommerce.order.model.Order;
import com.quickcommerce.order.model.ProcessedEvent;
import com.quickcommerce.order.repository.OrderRepository;
import com.quickcommerce.order.repository.ProcessedEventRepository;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentEventService {
    private final OrderRepository orders;
    private final ProcessedEventRepository processed;
    private final InventoryGateway inventory;
    private final PaymentGateway payments;
    private final Clock clock;

    @Transactional
    public EventOutcome onPaymentConfirmed(PaymentConfirmedMessage event) {
        if (processed.existsById(event.eventId())) {
            log.info("Duplicate event {} ignored", event.eventId());
            return EventOutcome.DUPLICATE;
        }
        EventOutcome outcome = settle(event);
        processed.save(new ProcessedEvent(event.eventId(), "payment-confirmed", clock.instant()));
        return outcome;
    }

    @Transactional
    public EventOutcome onPaymentFailed(PaymentFailedMessage event) {
        if (processed.existsById(event.eventId())) {
            log.info("Duplicate event {} ignored", event.eventId());
            return EventOutcome.DUPLICATE;
        }
        log.info("Payment attempt failed for order {}: {}", event.orderId(), event.reason());
        processed.save(new ProcessedEvent(event.eventId(), "payment-failed", clock.instant()));
        return EventOutcome.RECORDED;
    }

    private EventOutcome settle(PaymentConfirmedMessage event) {
        Optional<Order> found = orders.findByPublicId(event.orderId());
        if (found.isEmpty()) {
            log.warn("Payment confirmed for an unknown order {}", event.orderId());
            return EventOutcome.IGNORED;
        }
        Order order = found.get();
        return switch (order.getStatus()) {
            case PAID -> EventOutcome.IGNORED;
            case STOCK_RESERVED -> payReservedOrder(order);
            case CREATED, REJECTED, CANCELLED -> refundUnfulfillableOrder(order);
        };
    }

    private EventOutcome payReservedOrder(Order order) {
        try {
            inventory.confirm(order.getPublicId());
        } catch (StockNoLongerHeldException e) {
            order.cancel("STOCK_EXPIRED", clock.instant());
            orders.save(order);
            payments.refund(order.getPublicId());
            log.warn("Stock hold had expired for paid order {}: cancelled and refund requested", order.getPublicId());
            return EventOutcome.REFUND_REQUESTED;
        }
        order.markPaid(clock.instant());
        orders.save(order);
        log.info("Order paid: id={}", order.getPublicId());
        return EventOutcome.PAID;
    }

    private EventOutcome refundUnfulfillableOrder(Order order) {
        payments.refund(order.getPublicId());
        log.warn("Payment arrived for order {} in state {}: refund requested", order.getPublicId(), order.getStatus());
        return EventOutcome.REFUND_REQUESTED;
    }
}