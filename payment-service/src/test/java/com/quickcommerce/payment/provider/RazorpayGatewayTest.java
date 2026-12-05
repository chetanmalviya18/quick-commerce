package com.quickcommerce.payment.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.quickcommerce.payment.exception.PaymentProviderException;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class RazorpayGatewayTest {

    @Test
    void theOrderRequestCarriesTheAmountInPaiseCurrencyReceiptAndNotes() {
        JSONObject request = RazorpayGateway.buildOrderRequest(15500, "receipt-1", "o-1");

        assertEquals(15500L, request.getLong("amount"));
        assertEquals("INR", request.getString("currency"));
        assertEquals("receipt-1", request.getString("receipt"));
        assertEquals("o-1", request.getJSONObject("notes").getString("orderId"));
    }

    @Test
    void theAmountIsSentAsAWholeNumber() {
        JSONObject request = RazorpayGateway.buildOrderRequest(15500, "r", "o-1");
        assertEquals("15500", request.get("amount").toString());
    }

    @Test
    void theOrderIdIsReadFromRazorpaysAnswer() {
        JSONObject answer = new JSONObject("{\"id\":\"order_ABC123\",\"status\":\"created\"}");
        assertEquals("order_ABC123", RazorpayGateway.orderIdFrom(answer));
    }

    @Test
    void anAnswerWithoutAnIdBecomesAProviderException() {
        assertThrows(PaymentProviderException.class, () -> RazorpayGateway.orderIdFrom(new JSONObject("{}")));
    }

    @Test
    void theRefundRequestCarriesTheAmountInPaiseAndTheReceipt() {
        JSONObject request = RazorpayGateway.buildRefundRequest(15500, "refund-1");

        assertEquals(15500L, request.getLong("amount"));
        assertEquals("normal", request.getString("speed"));
        assertEquals("refund-1", request.getString("receipt"));
    }

    @Test
    void theRefundIdIsReadFromRazorpaysAnswer() {
        JSONObject answer = new JSONObject("{\"id\":\"rfnd_ABC123\",\"status\":\"processed\"}");
        assertEquals("rfnd_ABC123", RazorpayGateway.refundIdFrom(answer));
    }

    @Test
    void anAnswerWithoutARefundIdBecomesAProviderException() {
        assertThrows(PaymentProviderException.class, () -> RazorpayGateway.refundIdFrom(new JSONObject("{}")));
    }
}