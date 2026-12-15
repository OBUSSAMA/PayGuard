package dev.payguard.fraud;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "fraud_assessments")
@Getter @Setter @NoArgsConstructor
public class FraudAssessment {
    /** Score bands: 0.00-0.29 APPROVE, 0.30-0.69 REVIEW, 0.70-1.00 BLOCK. */
    public enum Decision {
        APPROVE, REVIEW, BLOCK;

        public static Decision fromScore(double score) {
            if (score < 0.30) return APPROVE;
            if (score < 0.70) return REVIEW;
            return BLOCK;
        }
    }

    public enum ReviewStatus { NOT_REQUIRED, PENDING, APPROVED, BLOCKED }

    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID merchantId;
    private UUID paymentId;
    private double score;
    @Enumerated(EnumType.STRING)
    private Decision decision;
    private String modelVersion;
    private String reasons;   // reasons joined with " | "
    private String features;  // JSON text: amount, hourOfDay, velocity1h (no personal data)
    private boolean cacheHit;
    @Enumerated(EnumType.STRING)
    private ReviewStatus reviewStatus = ReviewStatus.NOT_REQUIRED;
    private UUID reviewedBy;
    private String reviewedByName;
    private Instant reviewedAt;
    private String reviewNote;
    private Instant createdAt = Instant.now();
}
