package com.quickcommerce.order.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import com.quickcommerce.order.client.InventoryGateway;
import com.quickcommerce.order.client.PaymentGateway;
import com.quickcommerce.order.event.EventOutcome;
import com.quickcommerce.order.event.PaymentConfirmedMessage;
import com.quickcommerce.order.event.PaymentFailedMessage;
import com.quickcommerce.order.exception.InventoryUnavailableException;
import com.quickcommerce.order.exception.PaymentServiceUnavailableException;
import com.quickcommerce.order.exception.StockNoLongerHeldException;
import com.quickcommerce.order.model.Order;
import com.quickcommerce.order.model.OrderItem;
import com.quickcommerce.order.model.OrderStatus;
import com.quickcommerce.order.model.ProcessedEvent;
import com.quickcommerce.order.repository.OrderRepository;
import com.quickcommerce.order.repository.ProcessedEventRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PaymentEventServiceTest {
    private final OrderRepository orders = mock(OrderRepository.class);
    private final ProcessedEventRepository processed = mock(ProcessedEventRepository.class);
    private final InventoryGateway inventory = mock(InventoryGateway.class);
    private final PaymentGateway payments = mock(PaymentGateway.class);
    private final Instant now = Instant.parse("2026-12-12T10:00:00Z");
    private final PaymentEventService service =
            new PaymentEventService(orders, processed, inventory, payments, Clock.fixed(now, ZoneOffset.UTC));

    private Order orderIn(OrderStatus status) {
        Order order = new Order(5L, "key-1", "hash", List.of(new OrderItem(10L, "MILK-1L", "Milk 1L", 2, 6500)),
                2500, "12 MG Road", 24.5854, 73.7125, now);
        switch (status) {
            case STOCK_RESERVED -> order.markStockReserved(now.plusSeconds(600), now);
            case PAID -> {
                order.markStockReserved(now.plusSeconds(600), now);
                order.markPaid(now);
            }
            case REJECTED -> order.reject(now);
            case CANCELLED -> order.cancel("PAYMENT_TIMEOUT", now);
            default -> { }
        }
        when(orders.findByPublicId(order.getPublicId())).thenReturn(Optional.of(order));
        return order;
    }

    private PaymentConfirmedMessage confirmed(Order order) {
        return new PaymentConfirmedMessage("evt-1", order.getPublicId(), "p-1", "pay_1", 15500, "2026-12-12T10:00:00Z");
    }

    @Test
    void aConfirmedPaymentConfirmsTheStockAndMarksTheOrderPaid() {
        Order order = orderIn(OrderStatus.STOCK_RESERVED);

        EventOutcome outcome = service.onPaymentConfirmed(confirmed(order));

        assertEquals(EventOutcome.PAID, outcome);
        assertEquals(OrderStatus.PAID, order.getStatus());
        verify(inventory).confirm(order.getPublicId());
        verify(orders).save(order);
        verify(processed).save(any(ProcessedEvent.class));
        verifyNoInteractions(payments);
    }

    @Test
    void aRepeatedEventIsIgnored() {
        Order order = orderIn(OrderStatus.STOCK_RESERVED);
        when(processed.existsById("evt-1")).thenReturn(true);

        assertEquals(EventOutcome.DUPLICATE, service.onPaymentConfirmed(confirmed(order)));
        verifyNoInteractions(inventory, payments);
        assertEquals(OrderStatus.STOCK_RESERVED, order.getStatus());
    }

    @Test
    void anAlreadyPaidOrderIsLeftAlone() {
        Order order = orderIn(OrderStatus.PAID);

        assertEquals(EventOutcome.IGNORED, service.onPaymentConfirmed(confirmed(order)));
        verifyNoInteractions(inventory, payments);
    }

    @Test
    void aPaymentForAnUnknownOrderIsIgnored() {
        when(orders.findByPublicId("ghost")).thenReturn(Optional.empty());

        PaymentConfirmedMessage message = new PaymentConfirmedMessage("evt-1", "ghost", "p-1", "pay_1", 100, "t");

        assertEquals(EventOutcome.IGNORED, service.onPaymentConfirmed(message));
        verifyNoInteractions(inventory, payments);
    }

    @Test
    void aPaymentForACancelledOrderIsRefunded() {
        Order order = orderIn(OrderStatus.CANCELLED);

        assertEquals(EventOutcome.REFUND_REQUESTED, service.onPaymentConfirmed(confirmed(order)));
        verify(payments).refund(order.getPublicId());
        verifyNoInteractions(inventory);
        assertEquals(OrderStatus.CANCELLED, order.getStatus());
    }

    @Test
    void aPaymentForARejectedOrderIsRefunded() {
        Order order = orderIn(OrderStatus.REJECTED);

        assertEquals(EventOutcome.REFUND_REQUESTED, service.onPaymentConfirmed(confirmed(order)));
        verify(payments).refund(order.getPublicId());
    }

    @Test
    void whenTheStockHoldHasExpiredTheOrderIsCancelledAndRefunded() {
        Order order = orderIn(OrderStatus.STOCK_RESERVED);
        doThrow(new StockNoLongerHeldException()).when(inventory).confirm(order.getPublicId());

        assertEquals(EventOutcome.REFUND_REQUESTED, service.onPaymentConfirmed(confirmed(order)));

        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        assertEquals("STOCK_EXPIRED", order.getCancelReason());
        verify(payments).refund(order.getPublicId());
    }

    @Test
    void anUnavailableInventoryFailsTheEventSoItCanBeRetried() {
        Order order = orderIn(OrderStatus.STOCK_RESERVED);
        doThrow(new InventoryUnavailableException()).when(inventory).confirm(anyString());

        assertThrows(InventoryUnavailableException.class, () -> service.onPaymentConfirmed(confirmed(order)));

        assertEquals(OrderStatus.STOCK_RESERVED, order.getStatus());
        verify(processed, never()).save(any());
    }

    @Test
    void aFailedRefundFailsTheEventSoItCanBeRetried() {
        Order order = orderIn(OrderStatus.CANCELLED);
        doThrow(new PaymentServiceUnavailableException()).when(payments).refund(anyString());

        assertThrows(PaymentServiceUnavailableException.class, () -> service.onPaymentConfirmed(confirmed(order)));
        verify(processed, never()).save(any());
    }

    @Test
    void aFailedPaymentAttemptIsRecordedAndLeavesTheOrderOpen() {
        Order order = orderIn(OrderStatus.STOCK_RESERVED);
        PaymentFailedMessage message =
                new PaymentFailedMessage("evt-2", order.getPublicId(), "pay_9", "Card declined", "t");

        assertEquals(EventOutcome.RECORDED, service.onPaymentFailed(message));

        assertEquals(OrderStatus.STOCK_RESERVED, order.getStatus());
        verify(processed).save(any(ProcessedEvent.class));
        verifyNoInteractions(inventory, payments);
    }

    @Test
    void aRepeatedFailedEventIsIgnored() {
        when(processed.existsById("evt-2")).thenReturn(true);
        PaymentFailedMessage message = new PaymentFailedMessage("evt-2", "o-1", "pay_9", "Card declined", "t");

        assertEquals(EventOutcome.DUPLICATE, service.onPaymentFailed(message));
        verify(processed, never()).save(any());
    }
}