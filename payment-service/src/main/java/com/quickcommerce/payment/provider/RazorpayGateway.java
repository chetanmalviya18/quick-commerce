package com.quickcommerce.payment.provider;

import com.quickcommerce.payment.config.RazorpayProperties;
import com.quickcommerce.payment.exception.PaymentProviderException;
import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Refund;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.stereotype.Component;

/**
 * Isolates all Razorpay Java SDK code in one place so the rest of the service stays clean and easy to mock in tests.
 */
@Slf4j
@Component
public class RazorpayGateway {
    private final RazorpayClient client;

    public  RazorpayGateway(RazorpayProperties properties) {
        try {
            this.client = new RazorpayClient(properties.keyId(), properties.keySecret());
        } catch (RazorpayException e) {
            throw new IllegalStateException("Could not create the Razorpay client", e);
        }
    }

    /** Creates a Razorpay order for the amount in paise and returns Razorpay's order ID. */
    public String createOrder(long amountPaise, String receipt, String orderId) {
        try {
            Order order = client.orders.create(buildOrderRequest(amountPaise, receipt, orderId));
            return orderIdFrom(order.toJson());
        } catch (RazorpayException e) {
            log.error("Razorpay order creation failed: {}", e.getMessage());
            throw new PaymentProviderException();
        }
    }

    /** Refunds the full amount of a captured payment and returns Razorpay's refund ID. */
    public String refund(String razorpayPaymentId, long amountPaise, String receipt) {
        try {
            Refund refund = client.payments.refund(razorpayPaymentId, buildRefundRequest(amountPaise, receipt));
            return refundIdFrom(refund.toJson());
        } catch (RazorpayException e) {
            log.error("Razorpay refund failed: {}", e.getMessage());
            throw new PaymentProviderException();
        }
    }

    static JSONObject buildRefundRequest(long amountPaise, String receipt) {
        JSONObject request = new JSONObject();
        request.put("amount", amountPaise);
        request.put("speed", "normal");
        request.put("receipt", receipt);
        return request;
    }

    static String refundIdFrom(JSONObject refund) {
        String id = refund.optString("id", "");
        if (id.isBlank()) {
            log.error("Razorpay refund answer had no id");
            throw new PaymentProviderException();
        }
        return id;
    }

    static JSONObject buildOrderRequest(long amountPaise, String receipt, String orderId) {
        JSONObject request = new JSONObject();
        request.put("amount", amountPaise);
        request.put("currency", "INR");
        request.put("receipt", receipt);
        request.put("notes", new JSONObject().put("orderId", orderId));
        return request;
    }

    static String orderIdFrom(JSONObject order) {
        String id = order.optString("id", "");
        if (id.isBlank()) {
            log.error("Razorpay order answer had no id");
            throw new PaymentProviderException();
        }
        return id;
    }
}
