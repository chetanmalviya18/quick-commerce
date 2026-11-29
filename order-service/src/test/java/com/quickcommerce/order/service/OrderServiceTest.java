package com.quickcommerce.order.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import com.quickcommerce.order.cart.CartStore;
import com.quickcommerce.order.client.InventoryGateway;
import com.quickcommerce.order.dto.requestDto.AddressRequest;
import com.quickcommerce.order.dto.requestDto.CheckoutRequest;
import com.quickcommerce.order.dto.responsetDto.CheckoutResult;
import com.quickcommerce.order.dto.responsetDto.OrderResponse;
import com.quickcommerce.order.dto.responsetDto.ProductInfo;
import com.quickcommerce.order.dto.responsetDto.ReservationInfo;
import com.quickcommerce.order.exception.*;
import com.quickcommerce.order.model.Order;
import com.quickcommerce.order.model.OrderItem;
import com.quickcommerce.order.model.OrderStatus;
import com.quickcommerce.order.repository.OrderRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

class OrderServiceTest {
    private final OrderRepository orders = mock(OrderRepository.class);
    private final CartStore carts = mock(CartStore.class);
    private final InventoryGateway inventory = mock(InventoryGateway.class);
    private final Instant now = Instant.parse("2026-11-27T10:00:00Z");
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    private final OrderService service = new OrderService(orders, carts, inventory, clock, 2500);

    private final CheckoutRequest request = new CheckoutRequest(new AddressRequest("12 MG Road", 24.5854, 73.7125));
    private final ProductInfo milk = new ProductInfo(10L, "MILK-1L", "Milk 1L", 6500, 40);
    private final ReservationInfo held =
            new ReservationInfo("x", "HELD", now.plus(10, ChronoUnit.MINUTES), List.of());

    @BeforeEach
    void savesReturnTheSameOrder() {
        when(orders.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orders.saveAndFlush(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Order storedOrder(CheckoutRequest forRequest) {
        return new Order(5L, "key-1", OrderService.fingerprint(forRequest),
                List.of(new OrderItem(10L, "MILK-1L", "Milk 1L", 2, 6500)),
                2500, "12 MG Road", 24.5854, 73.7125, now);
    }

    private void noOrderYet() {
        when(orders.findByUserIdAndIdempotencyKey(5L, "key-1")).thenReturn(Optional.empty());
    }

    private void orderAlreadyStored(Order stored) {
        when(orders.findByUserIdAndIdempotencyKey(5L, "key-1")).thenReturn(Optional.of(stored));
    }

    @Test
    void checkoutPricesTheCartReservesStockAndClearsTheCart() {
        noOrderYet();
        when(carts.get(5L)).thenReturn(Map.of(10L, 2));
        when(inventory.getProduct(10L)).thenReturn(milk);
        when(inventory.reserve(anyString(), anyList())).thenReturn(held);

        CheckoutResult result = service.checkout(5L, "key-1", request);

        assertTrue(result.created());
        OrderResponse order = result.order();
        assertEquals("STOCK_RESERVED", order.status());
        assertEquals(13000, order.subtotalPaise());
        assertEquals(2500, order.deliveryFeePaise());
        assertEquals(15500, order.totalPaise());
        assertEquals(held.expiresAt(), order.reservedUntil());
        verify(carts).clear(5L);
    }

    @Test
    void repeatingTheRequestReturnsTheSameOrderWithoutReservingAgain() {
        Order stored = storedOrder(request);
        stored.markStockReserved(held.expiresAt(), now);
        orderAlreadyStored(stored);

        CheckoutResult result = service.checkout(5L, "key-1", request);

        assertFalse(result.created());
        assertEquals(stored.getPublicId(), result.order().orderId());
        verify(inventory, never()).reserve(anyString(), anyList());
        verify(carts, never()).clear(anyLong());
    }

    @Test
    void theSameKeyWithADifferentAddressIsRefused() {
        CheckoutRequest other = new CheckoutRequest(new AddressRequest("99 Other Street", 1.0, 2.0));
        orderAlreadyStored(storedOrder(other));

        assertThrows(IdempotencyKeyReuseException.class, () -> service.checkout(5L, "key-1", request));
    }

    @Test
    void repeatingAnInterruptedCheckoutResumesTheReservation() {
        orderAlreadyStored(storedOrder(request));
        when(inventory.reserve(anyString(), anyList())).thenReturn(held);

        CheckoutResult result = service.checkout(5L, "key-1", request);

        assertFalse(result.created());
        assertEquals("STOCK_RESERVED", result.order().status());
        verify(carts).clear(5L);
    }

    @Test
    void repeatingARejectedCheckoutIsRejectedAgain() {
        Order stored = storedOrder(request);
        stored.reject(now);
        orderAlreadyStored(stored);

        assertThrows(InsufficientStockException.class, () -> service.checkout(5L, "key-1", request));
    }

    @Test
    void anEmptyCartIsRefused() {
        noOrderYet();
        when(carts.get(5L)).thenReturn(Map.of());

        assertThrows(EmptyCartException.class, () -> service.checkout(5L, "key-1", request));
        verifyNoInteractions(inventory);
    }

    @Test
    void notEnoughStockRejectsTheOrderAndKeepsTheCart() {
        noOrderYet();
        when(carts.get(5L)).thenReturn(Map.of(10L, 2));
        when(inventory.getProduct(10L)).thenReturn(milk);
        when(inventory.reserve(anyString(), anyList())).thenThrow(new InsufficientStockException());

        assertThrows(InsufficientStockException.class, () -> service.checkout(5L, "key-1", request));

        ArgumentCaptor<Order> saved = ArgumentCaptor.forClass(Order.class);
        verify(orders).save(saved.capture());
        assertEquals(OrderStatus.REJECTED, saved.getValue().getStatus());
        verify(carts, never()).clear(anyLong());
    }

    @Test
    void anUnavailableInventoryLeavesTheOrderCreatedSoARetryCanFinishIt() {
        noOrderYet();
        when(carts.get(5L)).thenReturn(Map.of(10L, 2));
        when(inventory.getProduct(10L)).thenReturn(milk);
        when(inventory.reserve(anyString(), anyList())).thenThrow(new InventoryUnavailableException());

        assertThrows(InventoryUnavailableException.class, () -> service.checkout(5L, "key-1", request));

        verify(orders, never()).save(any());
        verify(carts, never()).clear(anyLong());
    }

    @Test
    void aRaceOnTheSameKeyReturnsTheWinnersOrder() {
        Order winner = storedOrder(request);
        winner.markStockReserved(held.expiresAt(), now);
        when(orders.findByUserIdAndIdempotencyKey(5L, "key-1"))
                .thenReturn(Optional.empty(), Optional.of(winner));
        when(carts.get(5L)).thenReturn(Map.of(10L, 2));
        when(inventory.getProduct(10L)).thenReturn(milk);
        when(orders.saveAndFlush(any(Order.class))).thenThrow(new DataIntegrityViolationException("duplicate"));

        CheckoutResult result = service.checkout(5L, "key-1", request);

        assertFalse(result.created());
        assertEquals(winner.getPublicId(), result.order().orderId());
        verify(inventory, never()).reserve(anyString(), anyList());
    }

    @Test
    void aBlankOrTooLongKeyIsRefused() {
        assertThrows(InvalidIdempotencyKeyException.class, () -> service.checkout(5L, " ", request));
        assertThrows(InvalidIdempotencyKeyException.class, () -> service.checkout(5L, "x".repeat(65), request));
    }

    @Test
    void getReturnsTheOwnersOrder() {
        Order stored = storedOrder(request);
        when(orders.findByPublicId(stored.getPublicId())).thenReturn(Optional.of(stored));

        assertEquals(stored.getPublicId(), service.get(stored.getPublicId(), 5L, false).orderId());
    }

    @Test
    void anotherUsersOrderLooksLikeItDoesNotExist() {
        Order stored = storedOrder(request);
        when(orders.findByPublicId(stored.getPublicId())).thenReturn(Optional.of(stored));

        assertThrows(OrderNotFoundException.class, () -> service.get(stored.getPublicId(), 6L, false));
    }

    @Test
    void anAdminCanReadAnyOrder() {
        Order stored = storedOrder(request);
        when(orders.findByPublicId(stored.getPublicId())).thenReturn(Optional.of(stored));

        assertEquals(stored.getPublicId(), service.get(stored.getPublicId(), 9L, true).orderId());
    }

    @Test
    void listMineReturnsTheUsersOrders() {
        when(orders.findTop50ByUserIdOrderByCreatedAtDesc(5L))
                .thenReturn(List.of(storedOrder(request), storedOrder(request)));

        assertEquals(2, service.listMine(5L).size());
    }

    @Test
    void cancelMarksTheOrderCancelledAndReleasesTheStock() {
        Order stored = storedOrder(request);
        stored.markStockReserved(held.expiresAt(), now);
        when(orders.findByPublicId(stored.getPublicId())).thenReturn(Optional.of(stored));

        OrderResponse res = service.cancel(stored.getPublicId(), 5L);

        assertEquals("CANCELLED", res.status());
        assertEquals("CUSTOMER_CANCELLED", stored.getCancelReason());
        verify(inventory).release(stored.getPublicId());
    }

    @Test
    void cancellingTwiceDoesNothingTheSecondTime() {
        Order stored = storedOrder(request);
        stored.cancel("CUSTOMER_CANCELLED", now);
        when(orders.findByPublicId(stored.getPublicId())).thenReturn(Optional.of(stored));

        assertEquals("CANCELLED", service.cancel(stored.getPublicId(), 5L).status());
        verify(inventory, never()).release(anyString());
    }

    @Test
    void aRejectedOrderCannotBeCancelled() {
        Order stored = storedOrder(request);
        stored.reject(now);
        when(orders.findByPublicId(stored.getPublicId())).thenReturn(Optional.of(stored));

        assertThrows(OrderNotCancellableException.class, () -> service.cancel(stored.getPublicId(), 5L));
    }

    @Test
    void cancelStillSucceedsWhenInventoryCannotBeReached() {
        Order stored = storedOrder(request);
        stored.markStockReserved(held.expiresAt(), now);
        when(orders.findByPublicId(stored.getPublicId())).thenReturn(Optional.of(stored));
        doThrow(new InventoryUnavailableException()).when(inventory).release(anyString());

        assertEquals("CANCELLED", service.cancel(stored.getPublicId(), 5L).status());
    }

    @Test
    void cancelOverdueCancelsUnpaidAndStuckOrders() {
        Order unpaid = storedOrder(request);
        unpaid.markStockReserved(now.minus(1, ChronoUnit.MINUTES), now);
        Order stuck = storedOrder(request);
        when(orders.findTop100ByStatusAndReservedUntilBefore(OrderStatus.STOCK_RESERVED, now))
                .thenReturn(List.of(unpaid));
        when(orders.findTop100ByStatusAndCreatedAtBefore(OrderStatus.CREATED, now.minus(2, ChronoUnit.MINUTES)))
                .thenReturn(List.of(stuck));

        int cancelled = service.cancelOverdue(2);

        assertEquals(2, cancelled);
        assertEquals("PAYMENT_TIMEOUT", unpaid.getCancelReason());
        assertEquals("RESERVATION_FAILED", stuck.getCancelReason());
        verify(inventory).release(unpaid.getPublicId());
        verify(inventory).release(stuck.getPublicId());
    }
}