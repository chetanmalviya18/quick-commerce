package com.quickcommerce.payment.provider;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.quickcommerce.payment.config.RazorpayProperties;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class SignatureVerifierTest {
    private static final byte[] BODY = "what do ya want for nothing?".getBytes(StandardCharsets.UTF_8);
    // HMAC-SHA256 of BODY with the key "Jefe" (RFC 4231, test case 2)
    private static final String VECTOR = "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843";

    private final SignatureVerifier verifier = new SignatureVerifier(
            new RazorpayProperties("https://api.razorpay.com/v1", "rzp_test_key", "Jefe", "Jefe"));

    private static String hmac(String secret, String text) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void aCorrectWebhookSignatureIsAccepted() {
        assertTrue(verifier.isValidWebhookSignature(BODY, VECTOR));
    }

    @Test
    void aSignatureForADifferentBodyIsRejected() {
        byte[] changed = "what do ya want for something?".getBytes(StandardCharsets.UTF_8);
        assertFalse(verifier.isValidWebhookSignature(changed, VECTOR));
    }

    @Test
    void aMissingOrBlankSignatureIsRejected() {
        assertFalse(verifier.isValidWebhookSignature(BODY, null));
        assertFalse(verifier.isValidWebhookSignature(BODY, "  "));
    }

    @Test
    void withoutAWebhookSecretEveryWebhookIsRefused() {
        SignatureVerifier unconfigured = new SignatureVerifier(
                new RazorpayProperties("https://api.razorpay.com/v1", "rzp_test_key", "Jefe", ""));
        assertFalse(unconfigured.isValidWebhookSignature(BODY, VECTOR));
    }

    @Test
    void theCheckoutSignatureCoversTheOrderIdAndThePaymentIdWithTheKeySecret() throws Exception {
        String good = hmac("Jefe", "order_AAA|pay_1");

        assertTrue(verifier.isValidCheckoutSignature("order_AAA", "pay_1", good));
        assertFalse(verifier.isValidCheckoutSignature("order_AAA", "pay_2", good));
        assertFalse(verifier.isValidCheckoutSignature("order_BBB", "pay_1", good));
    }
}