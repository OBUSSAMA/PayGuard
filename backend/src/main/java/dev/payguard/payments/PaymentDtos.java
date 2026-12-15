package dev.payguard.payments;

import dev.payguard.fraud.FraudAssessment;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PaymentDtos {
    private PaymentDtos() { }

    public record CreatePaymentRequest(
            @NotNull @DecimalMin(value = "0.50", message = "Minimum amount is 0.50") @DecimalMax(value = "1000000", message = "Maximum amount is 1,000,000")
            @Digits(integer = 12, fraction = 2, message = "Use at most 2 decimals") BigDecimal amount,
            @NotBlank @Pattern(regexp = "USD|EUR|GBP|MAD", message = "Supported currencies: USD, EUR, GBP, MAD") String currency,
            @Size(max = 200) String description,
            @NotBlank @Size(max = 64) String customerRef) { }

    public record EventView(String type, String message, String actorName, Instant createdAt) { }

    public record PaymentView(UUID id, String reference, UUID merchantId, String merchantName, String merchantShortId,
                              BigDecimal amount, String currency, String description, String customerRef,
                              Payment.Status status, String failureReason, Double fraudScore,
                              FraudAssessment.Decision fraudDecision, UUID fraudAssessmentId,
                              String createdByName, String reviewedByName, String gatewayRef,
                              String idempotencyKey, String correlationId, String environment,
                              Instant createdAt, Instant updatedAt, List<EventView> events) { }

    public record CreateResult(PaymentView payment, boolean replayed) { }

    public record WebhookResult(String status) { }

    public record SimulationResult(String first, String second) { }
}
