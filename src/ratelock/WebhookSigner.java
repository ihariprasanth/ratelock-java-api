package ratelock;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * HMAC-SHA256 webhook payload signer and constant-time verifier.
 */
public final class WebhookSigner {
    private WebhookSigner() {}

    public static String signHex(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(raw.length * 2);
            for (byte b : raw) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign payload", e);
        }
    }

    public static boolean verify(String secret, String payload, String signatureHex) {
        String expected = signHex(secret, payload);
        return MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.US_ASCII),
            signatureHex.toLowerCase().getBytes(StandardCharsets.US_ASCII)
        );
    }
}
