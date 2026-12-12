package com.quickcommerce.order.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.springframework.util.backoff.BackOffExecution;

class KafkaErrorHandlingConfigTest {

    @Test
    void aFailedMessageGoesToATopicNamedLikeTheOriginalPlusDlt() {
        ConsumerRecord<String, String> record = new ConsumerRecord<>("payment-confirmed", 2, 15L, "key", "value");

        TopicPartition destination =
                KafkaErrorHandlingConfig.deadLetterDestination(record, new RuntimeException("boom"));

        assertEquals("payment-confirmed.DLT", destination.topic());
        assertEquals(-1, destination.partition());
    }

    @Test
    void retriesPauseLongerEachTimeAndStopAfterFive() {
        BackOffExecution execution = KafkaErrorHandlingConfig.backOff().start();

        assertEquals(1000L, execution.nextBackOff());
        assertEquals(2000L, execution.nextBackOff());
        assertEquals(4000L, execution.nextBackOff());
        assertEquals(8000L, execution.nextBackOff());
        assertEquals(16000L, execution.nextBackOff());
        assertEquals(BackOffExecution.STOP, execution.nextBackOff());
    }
}
