package dev.payguard;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.payguard.payments.WebhookSignature;
import org.junit.jupiter.api.Test;

class WebhookSignatureTest {
    private static final String SECRET = "whsec_test";
    private static final String BODY = "{\"id\":\"evt_1\",\"type\":\"payment_intent.succeeded\"}";

    @Test
    void acceptsAValidSignature() {
        long now = 1_800_000_000L;
        String header = WebhookSignature.header(SECRET, now, BODY);
        assertTrue(WebhookSignature.verify(SECRET, header, BODY, now + 10, 300));
    }

    @Test
    void rejectsATamperedPayload() {
        long now = 1_800_000_000L;
        String header = WebhookSignature.header(SECRET, now, BODY);
        assertFalse(WebhookSignature.verify(SECRET, header, BODY.replace("succeeded", "failed"), now, 300));
    }

    @Test
    void rejectsTheWrongSecret() {
        long now = 1_800_000_000L;
        String header = WebhookSignature.header("another_secret", now, BODY);
        assertFalse(WebhookSignature.verify(SECRET, header, BODY, now, 300));
    }

    @Test
    void rejectsAnOldTimestamp() {
        long now = 1_800_000_000L;
        String header = WebhookSignature.header(SECRET, now - 1000, BODY);
        assertFalse(WebhookSignature.verify(SECRET, header, BODY, now, 300));
    }

    @Test
    void rejectsMissingOrBrokenHeaders() {
        assertFalse(WebhookSignature.verify(SECRET, null, BODY, 1, 300));
        assertFalse(WebhookSignature.verify(SECRET, "garbage", BODY, 1, 300));
    }
}
