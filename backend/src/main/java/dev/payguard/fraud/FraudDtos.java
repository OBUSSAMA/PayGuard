package dev.payguard.fraud;

import dev.payguard.payments.PaymentDtos.EventView;
import dev.payguard.identity.IdentityDtos.AuditView;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class FraudDtos {
    private FraudDtos() { }

    public record ScoreRequest(@NotNull @DecimalMin("0.01") @DecimalMax("1000000") BigDecimal amount,
                               @Min(0) @Max(23) int hourOfDay, @Min(0) @Max(20) int velocity1h) { }

    public record ScoreResponse(double score, FraudAssessment.Decision decision, String modelVersion, List<String> reasons, boolean cacheHit) { }

    public record ReviewDecisionRequest(@NotNull ReviewChoice decision, @Size(max = 300) String note) { }

    public enum ReviewChoice { APPROVE, BLOCK }

    public record AssessmentView(UUID id, UUID paymentId, String paymentReference, BigDecimal amount, String currency,
                                 String customerRef, String paymentStatus, double score, FraudAssessment.Decision decision,
                                 String modelVersion, List<String> reasons, Map<String, Object> features, boolean cacheHit,
                                 FraudAssessment.ReviewStatus reviewStatus, String reviewedByName, Instant reviewedAt,
                                 String reviewNote, Instant createdAt, List<EventView> timeline, List<AuditView> reviewHistory) { }

    public record ModelInfo(String version, String algorithm, String trainedAt, String trainingNote,
                            Map<String, Double> weights, List<String> bands) { }
}
