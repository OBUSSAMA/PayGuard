package dev.payguard.payments;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.payguard.common.ApiException;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles gateway webhooks: 1) verify the signature, 2) drop duplicates, 3) apply the result.
 * Duplicate protection: Redis SET NX EX (fast) AND the webhook_events table (the real record).
 */
@Service
public class WebhookService {
    private static final Logger log = LoggerFactory.getLogger(WebhookService.class);

    private final String secret;
    private final StringRedisTemplate redis;
    private final WebhookEventRepository processed;
    private final PaymentService payments;
    private final ObjectMapper mapper;
    private final MeterRegistry meters;

    public WebhookService(@Value("${payguard.webhook.secret}") String secret, StringRedisTemplate redis,
                          WebhookEventRepository processed, PaymentService payments, ObjectMapper mapper, MeterRegistry meters) {
        this.secret = secret; this.redis = redis; this.processed = processed; this.payments = payments;
        this.mapper = mapper; this.meters = meters;
    }

    public String sign(String payload) {
        return WebhookSignature.header(secret, Instant.now().getEpochSecond(), payload);
    }

    /** Returns PROCESSED, DUPLICATE or IGNORED. Throws 400 on a bad signature. */
    @Transactional
    public String handle(String payload, String signatureHeader) {
        if (!WebhookSignature.verify(secret, signatureHeader, payload, Instant.now().getEpochSecond(), 300)) {
            meters.counter("payguard.webhook", "result", "bad_signature").increment();
            throw ApiException.badRequest("Invalid webhook signature");
        }
        try {
            JsonNode event = mapper.readTree(payload);
            String eventId = event.path("id").asText();
            String type = event.path("type").asText();
            if (eventId.isBlank() || type.isBlank()) throw ApiException.badRequest("Malformed event");

            if (isDuplicate(eventId)) {
                meters.counter("payguard.webhook", "result", "duplicate").increment();
                return "DUPLICATE";
            }
            WebhookEvent we = new WebhookEvent();
            we.setEventId(eventId);
            we.setType(type);
            processed.save(we);

            UUID paymentId = UUID.fromString(event.path("data").path("paymentId").asText());
            switch (type) {
                case "payment_intent.succeeded" -> payments.applyGatewayResult(paymentId, true);
                case "payment_intent.payment_failed" -> payments.applyGatewayResult(paymentId, false);
                default -> { return "IGNORED"; }
            }
            meters.counter("payguard.webhook", "result", "processed").increment();
            return "PROCESSED";
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw ApiException.badRequest("Malformed event");
        }
    }

    private boolean isDuplicate(String eventId) {
        try {
            Boolean first = redis.opsForValue().setIfAbsent("webhook:evt:" + eventId, "1", Duration.ofHours(24));
            if (Boolean.FALSE.equals(first)) return true;
        } catch (Exception e) {
            log.warn("Redis unavailable: webhook de-duplication uses the database only");
        }
        return processed.existsById(eventId);
    }
}
