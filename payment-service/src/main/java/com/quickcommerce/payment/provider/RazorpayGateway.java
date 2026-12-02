package com.quickcommerce.payment.provider;

import com.quickcommerce.payment.config.RazorpayProperties;
import com.quickcommerce.payment.exception.PaymentProviderException;
import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.stereotype.Component;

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
