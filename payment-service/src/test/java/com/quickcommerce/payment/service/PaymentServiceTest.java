package com.quickcommerce.payment.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import com.quickcommerce.payment.client.OrderGateway;
import com.quickcommerce.payment.config.RazorpayProperties;
import com.quickcommerce.payment.dto.responseDto.OrderInfo;
import com.quickcommerce.payment.dto.responseDto.PaymentResult;
import com.quickcommerce.payment.exception.*;
import com.quickcommerce.payment.model.Payment;
import com.quickcommerce.payment.provider.RazorpayGateway;
import com.quickcommerce.payment.repository.PaymentRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class PaymentServiceTest {
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final OrderGateway orders = mock(OrderGateway.class);
    private final RazorpayGateway razorpay = mock(RazorpayGateway.class);
    private final RazorpayProperties props =
            new RazorpayProperties("https://api.razorpay.com/v1", "rzp_test_key", "secret", "hook");
    private final Instant now = Instant.parse("2026-11-30T10:00:00Z");
    private final PaymentService service =
            new PaymentService(payments, orders, razorpay, props, Clock.fixed(now, ZoneOffset.UTC));

    private final OrderInfo payable = new OrderInfo("o-1", "STOCK_RESERVED", 15500);

    @BeforeEach
    void saveReturnsTheSamePayment() {
        when(payments.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Payment stored() {
        return new Payment("o-1", 5L, 15500, "order_AAA", now);
    }

    @Test
    void createsARazorpayOrderForThePayableOrderUsingTheOrdersAmount() {
        when(orders.getOrder("o-1")).thenReturn(payable);
        when(payments.findByOrderId("o-1")).thenReturn(Optional.empty());
        when(razorpay.createOrder(15500, "o-1", "o-1")).thenReturn("order_AAA");

        PaymentResult result = service.create("o-1", 5L);

        assertTrue(result.created());
        assertEquals("order_AAA", result.payment().razorpayOrderId());
        assertEquals(15500, result.payment().amountPaise());
        assertEquals("INR", result.payment().currency());
        assertEquals("CREATED", result.payment().status());
        assertEquals("rzp_test_key", result.payment().razorpayKeyId());
    }

    @Test
    void askingAgainReturnsTheSamePaymentWithoutCallingRazorpay() {
        Payment existing = stored();
        when(orders.getOrder("o-1")).thenReturn(payable);
        when(payments.findByOrderId("o-1")).thenReturn(Optional.of(existing));

        PaymentResult result = service.create("o-1", 5L);

        assertFalse(result.created());
        assertEquals(existing.getPublicId(), result.payment().paymentId());
        verifyNoInteractions(razorpay);
    }

    @Test
    void anOrderThatCannotBePaidIsRefused() {
        when(orders.getOrder("o-1")).thenReturn(new OrderInfo("o-1", "CANCELLED", 15500));
        when(payments.findByOrderId("o-1")).thenReturn(Optional.empty());

        assertThrows(OrderNotPayableException.class, () -> service.create("o-1", 5L));
        verifyNoInteractions(razorpay);
    }

    @Test
    void anUnpaidPaymentIsNotHandedOutForACancelledOrder() {
        when(orders.getOrder("o-1")).thenReturn(new OrderInfo("o-1", "CANCELLED", 15500));
        when(payments.findByOrderId("o-1")).thenReturn(Optional.of(stored()));

        assertThrows(OrderNotPayableException.class, () -> service.create("o-1", 5L));
    }

    @Test
    void anOrderLookupFailureStopsEverything() {
        when(orders.getOrder("o-1")).thenThrow(new OrderNotFoundException());

        assertThrows(OrderNotFoundException.class, () -> service.create("o-1", 5L));
        verifyNoInteractions(razorpay);
        verify(payments, never()).saveAndFlush(any());
    }

    @Test
    void aRazorpayFailureSavesNothing() {
        when(orders.getOrder("o-1")).thenReturn(payable);
        when(payments.findByOrderId("o-1")).thenReturn(Optional.empty());
        when(razorpay.createOrder(anyLong(), anyString(), anyString())).thenThrow(new PaymentProviderException());

        assertThrows(PaymentProviderException.class, () -> service.create("o-1", 5L));
        verify(payments, never()).saveAndFlush(any());
    }

    @Test
    void aRaceOnTheSameOrderReturnsTheWinnersPayment() {
        Payment winner = stored();
        when(orders.getOrder("o-1")).thenReturn(payable);
        when(payments.findByOrderId("o-1")).thenReturn(Optional.empty(), Optional.of(winner));
        when(razorpay.createOrder(anyLong(), anyString(), anyString())).thenReturn("order_BBB");
        when(payments.saveAndFlush(any(Payment.class))).thenThrow(new DataIntegrityViolationException("duplicate"));

        PaymentResult result = service.create("o-1", 5L);

        assertFalse(result.created());
        assertEquals(winner.getPublicId(), result.payment().paymentId());
    }

    @Test
    void theOwnerCanReadTheirPayment() {
        when(payments.findByOrderId("o-1")).thenReturn(Optional.of(stored()));
        assertEquals("order_AAA", service.getForOrder("o-1", 5L, false).razorpayOrderId());
    }

    @Test
    void anotherUsersPaymentLooksLikeItDoesNotExist() {
        when(payments.findByOrderId("o-1")).thenReturn(Optional.of(stored()));
        assertThrows(PaymentNotFoundException.class, () -> service.getForOrder("o-1", 6L, false));
    }

    @Test
    void anAdminCanReadAnyPayment() {
        when(payments.findByOrderId("o-1")).thenReturn(Optional.of(stored()));
        assertEquals("order_AAA", service.getForOrder("o-1", 9L, true).razorpayOrderId());
    }
}