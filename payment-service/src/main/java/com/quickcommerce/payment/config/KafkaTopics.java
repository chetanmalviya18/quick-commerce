package com.quickcommerce.payment.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopics {
    public static final String PAYMENT_CONFIRMED = "payment-confirmed";
    public static final String PAYMENT_FAILED = "payment-failed";

    @Bean
    public NewTopic paymentConfirmedTopic() {
        return TopicBuilder.name(PAYMENT_CONFIRMED).partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic paymentFailedTopic() {
        return TopicBuilder.name(PAYMENT_FAILED).partitions(3).replicas(1).build();
    }
}
