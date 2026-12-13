package com.quickcommerce.order.event;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.quickcommerce.order.service.PaymentEventService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PaymentEventListenerTest {
    private final PaymentEventService service = mock(PaymentEventService.class);
    private final PaymentEventListener listener = new PaymentEventListener(service, new ObjectMapper());

    private static final String CONFIRMED = """
            {"eventId":"evt-1","orderId":"o-1","paymentId":"p-1","razorpayPaymentId":"pay_1","amountPaise":15500,"occurredAt":"2026-12-12T10:00:00Z"}
            """;
    private static final String FAILED = """
            {"eventId":"evt-2","orderId":"o-1","razorpayPaymentId":"pay_9","reason":"Card declined","occurredAt":"2026-12-12T10:00:00Z"}
            """;

    @Test
    void aConfirmedMessageIsParsedAndHandedToTheService() {
        listener.handle("payment-confirmed", CONFIRMED.strip());

        ArgumentCaptor<PaymentConfirmedMessage> message = ArgumentCaptor.forClass(PaymentConfirmedMessage.class);
        verify(service).onPaymentConfirmed(message.capture());
        assertEquals("evt-1", message.getValue().eventId());
        assertEquals("o-1", message.getValue().orderId());
        assertEquals(15500, message.getValue().amountPaise());
    }

    @Test
    void aFailedMessageIsParsedAndHandedToTheService() {
        listener.handle("payment-failed", FAILED.strip());

        ArgumentCaptor<PaymentFailedMessage> message = ArgumentCaptor.forClass(PaymentFailedMessage.class);
        verify(service).onPaymentFailed(message.capture());
        assertEquals("Card declined", message.getValue().reason());
    }

    @Test
    void aMessageThatCannotBeReadIsRejectedAsUnreadable() {
        assertThrows(IllegalArgumentException.class, () -> listener.handle("payment-confirmed", "not json"));
        verifyNoInteractions(service);
    }

    @Test
    void aMessageOnAnUnexpectedTopicIsIgnored() {
        listener.handle("something-else", CONFIRMED.strip());
        verifyNoInteractions(service);
    }
}
