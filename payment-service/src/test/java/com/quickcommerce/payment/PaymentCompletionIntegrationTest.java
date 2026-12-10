package com.quickcommerce.payment;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.quickcommerce.payment.model.OutboxEvent;
import com.quickcommerce.payment.model.OutboxStatus;
import com.quickcommerce.payment.model.Payment;
import com.quickcommerce.payment.model.PaymentStatus;
import com.quickcommerce.payment.provider.RazorpayGateway;
import com.quickcommerce.payment.repository.OutboxRepository;
import com.quickcommerce.payment.repository.PaymentRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:paymentdone;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration",
        "app.razorpay.base-url=https://api.razorpay.com/v1",
        "app.razorpay.key-id=rzp_test_key",
        "app.razorpay.key-secret=secret",
        "app.razorpay.webhook-secret=hook",
        "app.outbox.interval-ms=3600000"
})
@AutoConfigureMockMvc
class PaymentCompletionIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired PaymentRepository payments;
    @Autowired OutboxRepository outbox;
    @MockitoBean RazorpayGateway razorpay;
    @MockitoBean KafkaTemplate<String, String> kafka;
    @MockitoBean JwtDecoder jwtDecoder;

    private Payment openPayment(String orderId, long userId, long amount) {
        return payments.save(new Payment(orderId, userId, amount, "order_" + orderId, Instant.now()));
    }

    private static String hmac(String secret, String text) throws Exception {
        return hmac(secret, text.getBytes(StandardCharsets.UTF_8));
    }

    private static String hmac(String secret, byte[] data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(data));
    }

    private static String webhookJson(String type, String razorpayOrderId, String paymentId, long amount) {
        return """
                {"event":"%s","payload":{"payment":{"entity":{"id":"%s","order_id":"%s","amount":%d,"error_description":"Card declined"}}}}
                """.formatted(type, paymentId, razorpayOrderId, amount).strip();
    }

    private ResultActions webhook(String body, String eventId, String signature) throws Exception {
        return mvc.perform(post("/api/v1/payments/webhook/razorpay")
                .header("X-Razorpay-Signature", signature)
                .header("X-Razorpay-Event-Id", eventId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions signedWebhook(String type, String orderId, String paymentId, long amount, String eventId)
            throws Exception {
        String body = webhookJson(type, "order_" + orderId, paymentId, amount);
        return webhook(body, eventId, hmac("hook", body));
    }

    private List<OutboxEvent> queued(String orderId, String topic) {
        return outbox.findTop50ByStatusOrderByIdAsc(OutboxStatus.PENDING).stream()
                .filter(e -> e.getEventKey().equals(orderId) && e.getTopic().equals(topic))
                .toList();
    }

    private PaymentStatus statusOf(String orderId) {
        return payments.findByOrderId(orderId).orElseThrow().getStatus();
    }

    private JwtRequestPostProcessor customer(long userId) {
        return jwt().jwt(j -> j.subject(String.valueOf(userId)))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    private JwtRequestPostProcessor service() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_SERVICE"));
    }

    @Test
    void aSignedCapturedWebhookConfirmsThePaymentAndQueuesOneEvent() throws Exception {
        openPayment("it-1", 301L, 15500);

        signedWebhook("payment.captured", "it-1", "pay_1", 15500, "evt-1a")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("processed"));

        assertEquals(PaymentStatus.CAPTURED, statusOf("it-1"));
        assertEquals(1, queued("it-1", "payment-confirmed").size());
    }

    @Test
    void theSameEventSentTwiceQueuesOneEvent() throws Exception {
        openPayment("it-2", 302L, 15500);

        signedWebhook("payment.captured", "it-2", "pay_2", 15500, "evt-2a").andExpect(status().isOk());
        signedWebhook("payment.captured", "it-2", "pay_2", 15500, "evt-2a")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("duplicate"));

        assertEquals(1, queued("it-2", "payment-confirmed").size());
    }

    @Test
    void twoDifferentEventsForTheSamePaymentQueueOneEvent() throws Exception {
        openPayment("it-3", 303L, 15500);

        signedWebhook("payment.captured", "it-3", "pay_3", 15500, "evt-3a").andExpect(status().isOk());
        signedWebhook("payment.captured", "it-3", "pay_3", 15500, "evt-3b")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ignored"));

        assertEquals(1, queued("it-3", "payment-confirmed").size());
    }

    @Test
    void aWrongSignatureChangesNothing() throws Exception {
        openPayment("it-4", 304L, 15500);
        String body = webhookJson("payment.captured", "order_it-4", "pay_4", 15500);

        webhook(body, "evt-4a", "deadbeef").andExpect(status().isUnauthorized());

        assertEquals(PaymentStatus.CREATED, statusOf("it-4"));
        assertTrue(queued("it-4", "payment-confirmed").isEmpty());
    }

    @Test
    void aFailedAttemptKeepsThePaymentOpenAndQueuesAFailedEvent() throws Exception {
        openPayment("it-5", 305L, 15500);

        signedWebhook("payment.failed", "it-5", "pay_5", 15500, "evt-5a").andExpect(status().isOk());

        assertEquals(PaymentStatus.CREATED, statusOf("it-5"));
        assertEquals("Card declined", payments.findByOrderId("it-5").orElseThrow().getLastFailureReason());
        assertEquals(1, queued("it-5", "payment-failed").size());
        assertTrue(queued("it-5", "payment-confirmed").isEmpty());
    }

    @Test
    void aWrongAmountIsNotConfirmed() throws Exception {
        openPayment("it-6", 306L, 15500);

        signedWebhook("payment.captured", "it-6", "pay_6", 100, "evt-6a")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ignored"));

        assertEquals(PaymentStatus.CREATED, statusOf("it-6"));
        assertTrue(queued("it-6", "payment-confirmed").isEmpty());
    }

    @Test
    void theCustomersConfirmationAndTheWebhookTogetherQueueOneEvent() throws Exception {
        openPayment("it-7", 307L, 15500);
        String signature = hmac("secret", "order_it-7|pay_7");

        mvc.perform(post("/api/v1/payments/verify").with(customer(307L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayOrderId\":\"order_it-7\",\"razorpayPaymentId\":\"pay_7\",\"razorpaySignature\":\""
                                + signature + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CAPTURED"));
        signedWebhook("payment.captured", "it-7", "pay_7", 15500, "evt-7a")
                .andExpect(jsonPath("$.status").value("ignored"));

        assertEquals(1, queued("it-7", "payment-confirmed").size());
    }

    @Test
    void aBadCustomerSignatureReturns401AndChangesNothing() throws Exception {
        openPayment("it-8", 308L, 15500);

        mvc.perform(post("/api/v1/payments/verify").with(customer(308L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayOrderId\":\"order_it-8\",\"razorpayPaymentId\":\"pay_8\",\"razorpaySignature\":\"nope\"}"))
                .andExpect(status().isUnauthorized());

        assertEquals(PaymentStatus.CREATED, statusOf("it-8"));
    }

    @Test
    void aCapturedPaymentCanBeRefundedAndRefundingTwiceIsHarmless() throws Exception {
        openPayment("it-9", 309L, 15500);
        signedWebhook("payment.captured", "it-9", "pay_9", 15500, "evt-9a").andExpect(status().isOk());
        when(razorpay.refund(eq("pay_9"), eq(15500L), anyString())).thenReturn("rfnd_1");

        mvc.perform(post("/api/v1/payments/order/it-9/refund").with(service()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"));
        mvc.perform(post("/api/v1/payments/order/it-9/refund").with(service()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"));

        verify(razorpay, times(1)).refund(eq("pay_9"), eq(15500L), anyString());
    }

    @Test
    void aPaymentThatWasNeverCapturedCannotBeRefunded() throws Exception {
        openPayment("it-10", 310L, 15500);

        mvc.perform(post("/api/v1/payments/order/it-10/refund").with(service()))
                .andExpect(status().isConflict());
    }
}