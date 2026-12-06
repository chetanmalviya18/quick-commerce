package com.quickcommerce.payment.provider;

import com.quickcommerce.payment.config.RazorpayProperties;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Checks HMAC-SHA256 signatures to prove confirmations and webhooks genuinely came from Razorpay.
 */
@Component
public class SignatureVerifier {
    private final RazorpayProperties props;

    public SignatureVerifier(RazorpayProperties props) {
        this.props = props;
    }

    /** The customer's confirmation: HMAC of "orderId|paymentId" with the key secret. */
    public boolean isValidCheckoutSignature(String razorpayOrderId, String razorpayPaymentId, String signature) {
        String text = razorpayOrderId + "|" + razorpayPaymentId;
        return matches(props.keySecret(), text.getBytes(StandardCharsets.UTF_8), signature);
    }

    /** The webhook: HMAC of the exact request body with the webhook secret. */
    public boolean isValidWebhookSignature(byte[] body, String signature) {
        String secret = props.webhookSecret();
        // Fail closed: if no webhook secret is set, reject all webhook requests.
        if (secret == null || secret.isBlank()) {
            return false;
        }
        return matches(secret, body, signature);
    }

    private static boolean matches(String secret, byte[] data, String signature) {
        if (signature == null || signature.isBlank()) {
            return false;
        }

        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String expected = HexFormat.of().formatHex(mac.doFinal(data));
            byte[] given = signature.trim().toLowerCase().getBytes(StandardCharsets.UTF_8);
            // Constant-time comparison prevents attackers from guessing the signature byte-by-byte.
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), given);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }

    }
}
