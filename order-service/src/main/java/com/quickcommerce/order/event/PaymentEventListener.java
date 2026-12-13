package com.quickcommerce.order.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.quickcommerce.order.service.PaymentEventService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentEventListener {
    private final PaymentEventService service;
    private final ObjectMapper mapper;

    @KafkaListener(topics = {"payment-confirmed", "payment-failed"})
    public void onMessage(String payload, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        handle(topic, payload);
    }

    void handle(String topic, String payload) {
        try {
            switch (topic) {
                case "payment-confirmed" ->
                        service.onPaymentConfirmed(mapper.readValue(payload, PaymentConfirmedMessage.class));
                case "payment-failed" ->
                        service.onPaymentFailed(mapper.readValue(payload, PaymentFailedMessage.class));
                default -> log.warn("Message on an unexpected topic: {}", topic);
            }
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Unreadable payment event", e);
        }
    }
}
