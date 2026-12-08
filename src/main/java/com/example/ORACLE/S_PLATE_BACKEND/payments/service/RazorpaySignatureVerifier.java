package com.example.ORACLE.S_PLATE_BACKEND.payments.service;

import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class RazorpaySignatureVerifier {

    public boolean verifyPaymentSignature(String razorpayOrderId,
                                          String razorpayPaymentId,
                                          String signature,
                                          String keySecret) {
        if (razorpayOrderId == null || razorpayPaymentId == null || signature == null
                || keySecret == null || keySecret.isBlank()) {
            return false;
        }
        String payload = razorpayOrderId + "|" + razorpayPaymentId;
        String expected = hmacSha256Hex(payload, keySecret);
        return constantTimeEquals(expected, signature.trim());
    }

    public boolean verifyWebhookSignature(String rawBody, String signature, String webhookSecret) {
        if (rawBody == null || signature == null || webhookSecret == null || webhookSecret.isBlank()) {
            return false;
        }
        String expected = hmacSha256Hex(rawBody, webhookSecret);
        return constantTimeEquals(expected, signature.trim());
    }

    public String hmacSha256Hex(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec spec = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(spec);
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(raw.length * 2);
            for (byte b : raw) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256", ex);
        }
    }

    private boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(
                a.toLowerCase().getBytes(StandardCharsets.UTF_8),
                b.toLowerCase().getBytes(StandardCharsets.UTF_8)
        );
    }
}
