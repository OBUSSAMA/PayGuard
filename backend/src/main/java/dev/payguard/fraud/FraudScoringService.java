package dev.payguard.fraud;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.payguard.common.Hashing;
import dev.payguard.fraud.FraudAssessment.Decision;
import dev.payguard.fraud.FraudModel.Features;
import dev.payguard.payments.Payment;
import dev.payguard.payments.PaymentRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Scores a transaction. Redis caches the result for a short time:
 *  - key = model version + hash of the (non-personal) features, so a new model never reuses old scores
 *  - if Redis is down, the model is simply called directly: scoring never depends on the cache
 */
@Service
public class FraudScoringService {
    private static final Logger log = LoggerFactory.getLogger(FraudScoringService.class);
    private static final Duration TTL = Duration.ofSeconds(60);

    public record ScoreResult(double score, Decision decision, String modelVersion, List<String> reasons, boolean cacheHit) { }

    record Cached(double score, List<String> reasons) { }

    private final FraudModel model;
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final FraudAssessmentRepository assessments;
    private final PaymentRepository payments;
    private final MeterRegistry meters;

    public FraudScoringService(FraudModel model, StringRedisTemplate redis, ObjectMapper mapper,
                               FraudAssessmentRepository assessments, PaymentRepository payments, MeterRegistry meters) {
        this.model = model; this.redis = redis; this.mapper = mapper;
        this.assessments = assessments; this.payments = payments; this.meters = meters;
    }

    public FraudModel model() { return model; }

    /** Scores raw features (used by the scoring API and by assess()). */
    public ScoreResult score(Features f) {
        String key = "fraud:score:" + model.version() + ":" + Hashing.sha256(f.canonical());
        try {
            String hit = redis.opsForValue().get(key);
            if (hit != null) {
                Cached c = mapper.readValue(hit, Cached.class);
                meters.counter("payguard.fraud.cache", "result", "hit").increment();
                return result(c.score(), c.reasons(), true);
            }
            meters.counter("payguard.fraud.cache", "result", "miss").increment();
        } catch (Exception e) {
            meters.counter("payguard.fraud.cache", "result", "error").increment();
            log.warn("Fraud cache unavailable, scoring directly ({})", e.getClass().getSimpleName());
        }
        FraudModel.Result r = model.score(f);
        try {
            redis.opsForValue().set(key, mapper.writeValueAsString(new Cached(r.score(), r.reasons())), TTL);
        } catch (Exception ignored) {
            // cache write is best effort
        }
        return result(r.score(), r.reasons(), false);
    }

    /** Scores a payment, stores the assessment and returns it. Velocity = other payments of this customer in the last hour. */
    public FraudAssessment assess(Payment p) {
        return assess(p, p.getCreatedAt());
    }

    public FraudAssessment assess(Payment p, Instant when) {
        long recent = payments.countByMerchantIdAndCustomerRefAndCreatedAtAfter(p.getMerchantId(), p.getCustomerRef(), when.minus(1, ChronoUnit.HOURS));
        int velocity = (int) Math.max(0, recent - 1); // minus the payment itself
        return assess(p, new Features(p.getAmount().doubleValue(), when.atZone(ZoneOffset.UTC).getHour(), velocity));
    }

    public FraudAssessment assess(Payment p, Features f) {
        ScoreResult r = score(f);
        FraudAssessment a = new FraudAssessment();
        a.setMerchantId(p.getMerchantId());
        a.setPaymentId(p.getId());
        a.setScore(r.score());
        a.setDecision(r.decision());
        a.setModelVersion(r.modelVersion());
        a.setReasons(String.join(" | ", r.reasons()));
        a.setFeatures(featuresJson(f));
        a.setCacheHit(r.cacheHit());
        a.setReviewStatus(r.decision() == Decision.REVIEW ? FraudAssessment.ReviewStatus.PENDING : FraudAssessment.ReviewStatus.NOT_REQUIRED);
        a.setCreatedAt(p.getCreatedAt());
        a = assessments.save(a);
        meters.counter("payguard.fraud.decisions", "decision", r.decision().name()).increment();
        return a;
    }

    public static String featuresJson(Features f) {
        return "{\"amount\":" + f.amount() + ",\"hourOfDay\":" + f.hourOfDay() + ",\"velocity1h\":" + f.velocity1h() + "}";
    }

    public static Map<String, Object> featuresMap(FraudAssessment a) {
        try {
            return new ObjectMapper().readValue(a.getFeatures(), new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() { });
        } catch (Exception e) {
            return Map.of();
        }
    }

    private ScoreResult result(double score, List<String> reasons, boolean hit) {
        return new ScoreResult(score, Decision.fromScore(score), model.version(), reasons, hit);
    }
}
