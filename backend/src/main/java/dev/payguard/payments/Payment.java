package dev.payguard.payments;

import dev.payguard.fraud.FraudAssessment;
import dev.payguard.identity.Merchant;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "payments")
@Getter @Setter @NoArgsConstructor
public class Payment {
    public enum Status { CREATED, PENDING, AUTHORIZED, CAPTURED, FAILED, REFUNDED, CANCELLED }

    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID merchantId;
    private UUID createdBy;
    private String createdByName;
    private String reference;
    private BigDecimal amount;
    private String currency;
    private String description;
    private String customerRef;
    @Enumerated(EnumType.STRING)
    private Status status = Status.CREATED;
    private String failureReason;
    private String idempotencyKey;
    private String correlationId;
    @Enumerated(EnumType.STRING)
    private Merchant.Environment environment = Merchant.Environment.SANDBOX;
    private String gatewayRef;
    private Double fraudScore;
    @Enumerated(EnumType.STRING)
    private FraudAssessment.Decision fraudDecision;
    private UUID fraudAssessmentId;
    private String reviewedByName;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();
}
