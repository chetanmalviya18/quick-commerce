package com.quickcommerce.order.client;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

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
import feign.Request;
import feign.RequestTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class InventoryGatewayTest {
    private final InventoryClient client = mock(InventoryClient.class);
    private final InventoryGateway gateway = new InventoryGateway(client);

    private Request request() {
        return Request.create(Request.HttpMethod.GET, "/api/v1/products/1", Map.of(), null, new RequestTemplate());
    }

    @Test
    void returnsTheProductWhenInventoryHasIt() {
        ProductInfo milk = new ProductInfo(5L, "MILK-1L", "Milk 1L", 6500, 40);
        when(client.getProduct(5L)).thenReturn(milk);
        assertEquals(milk, gateway.getProduct(5L));
    }

    @Test
    void aMissingProductBecomesProductNotFound() {
        when(client.getProduct(9L)).thenThrow(new FeignException.NotFound("not found", request(), null, Map.of()));
        assertThrows(ProductNotFoundException.class, () -> gateway.getProduct(9L));
    }

    @Test
    void anyOtherFailureBecomesInventoryUnavailable() {
        when(client.getProduct(5L))
                .thenThrow(new FeignException.InternalServerError("boom", request(), null, Map.of()));
        assertThrows(InventoryUnavailableException.class, () -> gateway.getProduct(5L));
    }

    private final List<OrderItem> items = List.of(new OrderItem(10L, "MILK-1L", "Milk 1L", 2, 6500));

    @Test
    void reserveSendsTheOrderIdAndTheItems() {
        ReservationInfo info = new ReservationInfo("o-1", "HELD", Instant.parse("2026-11-27T10:10:00Z"),
                List.of(new ReserveLine(10L, 2)));
        when(client.reserve(any())).thenReturn(info);

        assertEquals(info, gateway.reserve("o-1", items));
        verify(client).reserve(new ReserveRequest("o-1", List.of(new ReserveLine(10L, 2))));
    }

    @Test
    void aNotEnoughStockAnswerBecomesInsufficientStock() {
        byte[] body = "{\"error\":\"Not enough stock\"}".getBytes(StandardCharsets.UTF_8);
        when(client.reserve(any())).thenThrow(new FeignException.Conflict("conflict", request(), body, Map.of()));

        assertThrows(InsufficientStockException.class, () -> gateway.reserve("o-1", items));
    }

    @Test
    void anyOtherReserveFailureBecomesInventoryUnavailable() {
        when(client.reserve(any())).thenThrow(new FeignException.InternalServerError("boom", request(), null, Map.of()));

        assertThrows(InventoryUnavailableException.class, () -> gateway.reserve("o-1", items));
    }

    @Test
    void releasingAReservationThatDoesNotExistIsIgnored() {
        when(client.release(anyString())).thenThrow(new FeignException.NotFound("nf", request(), null, Map.of()));

        assertDoesNotThrow(() -> gateway.release("o-1"));
    }

    @Test
    void aFailedReleaseBecomesInventoryUnavailable() {
        when(client.release(anyString())).thenThrow(new FeignException.InternalServerError("boom", request(), null, Map.of()));

        assertThrows(InventoryUnavailableException.class, () -> gateway.release("o-1"));
    }

    @Test
    void confirmAsksInventoryToConfirmTheReservation() {
        when(client.confirm("o-1")).thenReturn(new ReservationInfo("o-1", "CONFIRMED",
                Instant.parse("2026-12-12T10:10:00Z"), List.of()));

        gateway.confirm("o-1");

        verify(client).confirm("o-1");
    }

    @Test
    void aReservationThatIsNoLongerActiveBecomesStockNoLongerHeld() {
        when(client.confirm(anyString())).thenThrow(new FeignException.Conflict("conflict", request(), null, Map.of()));

        assertThrows(StockNoLongerHeldException.class, () -> gateway.confirm("o-1"));
    }

    @Test
    void aMissingReservationBecomesStockNoLongerHeld() {
        when(client.confirm(anyString())).thenThrow(new FeignException.NotFound("nf", request(), null, Map.of()));

        assertThrows(StockNoLongerHeldException.class, () -> gateway.confirm("o-1"));
    }

    @Test
    void anyOtherConfirmFailureBecomesInventoryUnavailable() {
        when(client.confirm(anyString()))
                .thenThrow(new FeignException.InternalServerError("boom", request(), null, Map.of()));

        assertThrows(InventoryUnavailableException.class, () -> gateway.confirm("o-1"));
    }
}