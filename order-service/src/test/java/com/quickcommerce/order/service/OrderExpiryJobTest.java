package com.quickcommerce.order.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class OrderExpiryJobTest {
    @Test
    void runAsksTheServiceToCancelOverdueOrders() {
        OrderService service = mock(OrderService.class);
        when(service.cancelOverdue(2)).thenReturn(3);

        new OrderExpiryJob(service, 2).run();

        verify(service).cancelOverdue(2);
    }
}