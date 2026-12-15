package dev.payguard.payments;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Same scheme as Stripe webhooks: header "t=<unix seconds>,v1=<hex HMAC-SHA256 of "t.payload">".
 * Checks the signature (constant-time) and rejects old timestamps to stop replay attacks.
 */
public final class WebhookSignature {
    private WebhookSignature() { }

    public static String header(String secret, long timestamp, String payload) {
        return "t=" + timestamp + ",v1=" + hmac(secret, timestamp + "." + payload);
    }

    public static boolean verify(String secret, String header, String payload, long nowSeconds, long toleranceSeconds) {
        if (header == null || payload == null) return false;
        Long t = null;
        String v1 = null;
        for (String part : header.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length != 2) continue;
            if (kv[0].equals("t")) { try { t = Long.parseLong(kv[1]); } catch (NumberFormatException e) { return false; } }
            if (kv[0].equals("v1")) v1 = kv[1];
        }
        if (t == null || v1 == null) return false;
        if (Math.abs(nowSeconds - t) > toleranceSeconds) return false;
        String expected = hmac(secret, t + "." + payload);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), v1.getBytes(StandardCharsets.UTF_8));
    }

    private static String hmac(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
