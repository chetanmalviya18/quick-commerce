package com.quickcommerce.order.service;

import com.quickcommerce.order.cart.CartStore;
import com.quickcommerce.order.client.InventoryGateway;
import com.quickcommerce.order.dto.requestDto.AddressRequest;
import com.quickcommerce.order.dto.requestDto.CheckoutRequest;
import com.quickcommerce.order.dto.responsetDto.*;
import com.quickcommerce.order.exception.*;
import com.quickcommerce.order.model.Order;
import com.quickcommerce.order.model.OrderItem;
import com.quickcommerce.order.model.OrderStatus;
import com.quickcommerce.order.repository.OrderRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Slf4j
@Service
public class OrderService {
    private final OrderRepository orders;
    private final CartStore carts;
    private final InventoryGateway inventory;
    private final Clock clock;
    private final long deliveryFeePaise;

    public OrderService(OrderRepository orders, CartStore carts, InventoryGateway inventory, Clock clock,
                        @Value("${app.order.delivery-fee-paise}") long deliveryFeePaise) {
        this.orders = orders;
        this.carts = carts;
        this.inventory = inventory;
        this.clock = clock;
        this.deliveryFeePaise = deliveryFeePaise;
    }

    public CheckoutResult checkout(long userId, String idempotencyKey, CheckoutRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 64) {
            throw new InvalidIdempotencyKeyException();
        }
        String hash = fingerprint(request);

        Optional<Order> existingOrder = orders.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
        if (existingOrder.isPresent()) {
            return new CheckoutResult(resume(existingOrder.get(), hash), false);
        }

        Map<Long, Integer> cart = carts.get(userId);
        if (cart.isEmpty()) {
            throw new EmptyCartException();
        }
        List<OrderItem> items = priceItems(cart);

        AddressRequest address = request.deliveryAddress();
        Order order = new Order(userId, idempotencyKey, hash, items, deliveryFeePaise,
                address.line(), address.latitude(), address.longitude(), clock.instant());
        try {
            order = orders.saveAndFlush(order);
        } catch (DataIntegrityViolationException e) {
            // Another request with the same key won the race. Return its order.
            Order winner = orders.findByUserIdAndIdempotencyKey(userId, idempotencyKey).orElseThrow(() -> e);
            return new CheckoutResult(resume(winner, hash), false);
        }
        log.info("Order created: id={}, user id={}", order.getPublicId(), userId);
        return new CheckoutResult(reserve(order), true);
    }
    
    private OrderResponse resume(Order order, String hash) {
        if(!order.getRequestHash().equals(hash)) {
            throw new IdempotencyKeyReuseException();
        }
        return switch (order.getStatus()) {
            case CREATED -> reserve(order);
            case REJECTED -> throw new InsufficientStockException();
            default -> toResponse(order);
        };
    }

    private List<OrderItem> priceItems(Map<Long, Integer> cart) {
        List<OrderItem> items = new ArrayList<>();
        cart.forEach((productId, quantity) -> {
            ProductInfo product = inventory.getProduct(productId);
            items.add(new OrderItem(product.id(), product.sku(), product.name(), quantity, product.priceInPaise()));
        });
        return items;
    }

    public OrderResponse get(String publicId, long userId, boolean admin) {
        Order order = orders.findByPublicId(publicId)
                .filter(o -> admin || o.getUserId() == userId)
                .orElseThrow(OrderNotFoundException::new);
        return toResponse(order);
    }

    public List<OrderResponse> listMine(long userId) {
        return orders.findTop50ByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(OrderService::toResponse)
                .toList();
    }

    public OrderResponse cancel(String publicId, long userId) {
        Order order = orders.findByPublicId(publicId)
                .filter(o -> o.getUserId() == userId)
                .orElseThrow(OrderNotFoundException::new);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return toResponse(order);
        }
        if (order.getStatus() != OrderStatus.STOCK_RESERVED && order.getStatus() != OrderStatus.CREATED) {
            throw new OrderNotCancellableException();
        }
        cancelAndRelease(order, "CUSTOMER_CANCELLED", clock.instant());
        return toResponse(order);
    }

    /** Cancels unpaid orders whose reservation time has passed, and orders stuck before the reservation step. */
    public int cancelOverdue(int staleCreatedMinutes) {
        Instant now = clock.instant();
        List<Order> unpaid = orders.findTop100ByStatusAndReservedUntilBefore(OrderStatus.STOCK_RESERVED, now);
        unpaid.forEach(order -> cancelAndRelease(order, "PAYMENT_TIMEOUT", now));
        List<Order> stuck = orders.findTop100ByStatusAndCreatedAtBefore(OrderStatus.CREATED,
                now.minus(staleCreatedMinutes, ChronoUnit.MINUTES));
        stuck.forEach(order -> cancelAndRelease(order, "RESERVATION_FAILED", now));
        return unpaid.size() + stuck.size();
    }

    private void cancelAndRelease(Order order, String reason, Instant now) {
        order.cancel(reason, now);
        orders.save(order);
        try {
            inventory.release(order.getPublicId());
        } catch (InventoryUnavailableException e) {
            log.warn("Could not release stock for order {} now. The reservation will expire on its own.",
                    order.getPublicId());
        }
        log.info("Order cancelled: id={}, reason={}", order.getPublicId(), reason);
    }

    private OrderResponse reserve(Order order) {
        try {
            ReservationInfo reservationInfo = inventory.reserve(order.getPublicId(), order.getItems());
            order.markStockReserved(reservationInfo.expiresAt(), clock.instant());
            orders.save(order);
            carts.clear(order.getUserId());
            log.info("Stock reserved for order {}, held until {}", order.getPublicId(), reservationInfo.expiresAt());
            return toResponse(order);
        } catch (InsufficientStockException e) {
            order.reject(clock.instant());
            orders.save(order);
            log.info("Order rejected, not enough stock: id={}", order.getPublicId());
            throw e;
        }
    }

    static String fingerprint(CheckoutRequest request) {
        AddressRequest address = request.deliveryAddress();
        String canonical = address.line().trim() + "|" + address.latitude() + "|" + address.longitude();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static OrderResponse toResponse(Order order) {
        List<OrderItemResponse> items = order.getItems().stream()
                .map(item -> new
                        OrderItemResponse(item.getProductId(), item.getSku(), item.getName(),
                        item.getQuantity(), item.getUnitPricePaise()))
                .toList();
        return new OrderResponse(order.getPublicId(), order.getStatus().name(), items,
                order.getSubtotalPaise(), order.getDeliveryFeePaise(), order.getTotalPaise(),
                new AddressRequest(order.getAddressLine(), order.getLatitude(), order.getLongitude()),
                order.getReservedUntil(), order.getCreatedAt());
    }
}
