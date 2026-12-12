package com.quickcommerce.order.client;

import com.quickcommerce.order.dto.requestDto.ReserveRequest;
import com.quickcommerce.order.dto.responsetDto.ProductInfo;
import com.quickcommerce.order.dto.responsetDto.ReservationInfo;
import com.quickcommerce.order.dto.responsetDto.ReserveLine;
import com.quickcommerce.order.exception.InsufficientStockException;
import com.quickcommerce.order.exception.InventoryUnavailableException;
import com.quickcommerce.order.exception.ProductNotFoundException;
import com.quickcommerce.order.exception.StockNoLongerHeldException;
import com.quickcommerce.order.model.OrderItem;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Slf4j
@RequiredArgsConstructor
public class InventoryGateway {
    private final InventoryClient client;

    public ProductInfo getProduct(long id) {
        try {
            return client.getProduct(id);
        } catch (FeignException.NotFound e) {
            log.info("Product not found");
            throw new ProductNotFoundException();
        } catch (FeignException e) {
            log.error("Inventory call failed: status={}, message={}", e.status(), e.getMessage(), e);
            throw new InventoryUnavailableException();
        }
    }

    public ReservationInfo reserve(String orderId, List<OrderItem> items) {
        List<ReserveLine> lines = items.stream()
                .map(item -> new ReserveLine(item.getProductId(), item.getQuantity()))
                .toList();
        try {
            return client.reserve(new ReserveRequest(orderId, lines));
        } catch (FeignException.Conflict e) {
            if (e.contentUTF8().contains("Not enough stock")) {
                throw new InsufficientStockException();
            }
            log.error("Inventory refused the reservation: status={}", e.status());
            throw new InventoryUnavailableException();
        } catch (FeignException.NotFound e) {
            throw new ProductNotFoundException();
        } catch (FeignException e) {
            log.error("Inventory reserve call failed: status={}, message={}", e.status(), e.getMessage(), e);
            throw new InventoryUnavailableException();
        }
    }

    public void release(String orderId) {
        try {
            client.release(orderId);
        } catch (FeignException.NotFound e) {
            log.info("No reservation to release for order {}", orderId);
        } catch (FeignException e) {
            log.error("Inventory release call failed: status={}", e.status());
            throw new InventoryUnavailableException();
        }
    }

    /** Makes the stock reduction permanent. Safe to repeat. */
    public void confirm(String orderId) {
        try {
            client.confirm(orderId);
        } catch (FeignException.NotFound | FeignException.Conflict e) {
            log.warn("Inventory no longer holds stock for order {}: status={}", orderId, e.status());
            throw new StockNoLongerHeldException();
        } catch (FeignException e) {
            log.error("Inventory confirm call failed: status={}", e.status());
            throw new InventoryUnavailableException();
        }
    }
}
