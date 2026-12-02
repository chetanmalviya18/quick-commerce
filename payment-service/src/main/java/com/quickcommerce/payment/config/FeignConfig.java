package com.quickcommerce.payment.config;

import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableFeignClients(basePackages = "com.quickcommerce.payment.client")
public class FeignConfig {
}
