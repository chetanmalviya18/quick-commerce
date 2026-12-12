package com.quickcommerce.order.config;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import org.springframework.util.backoff.BackOff;

@Configuration
public class KafkaErrorHandlingConfig {

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<?, ?> template) {
        DeadLetterPublishingRecoverer recoverer =
                new DeadLetterPublishingRecoverer(template, KafkaErrorHandlingConfig::deadLetterDestination);
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff());
        // A message that cannot even be read will never become readable, so do not retry it.
        handler.addNotRetryableExceptions(IllegalArgumentException.class);
        return handler;
    }

    static TopicPartition deadLetterDestination(ConsumerRecord<?, ?> record, Exception exception) {
        return new TopicPartition(record.topic() + ".DLT", -1);
    }

    static BackOff backOff() {
        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(5);
        backOff.setInitialInterval(1000L);
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(16000L);
        return backOff;
    }
}
