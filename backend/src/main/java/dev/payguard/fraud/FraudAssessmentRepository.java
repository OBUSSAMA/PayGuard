package dev.payguard.fraud;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface FraudAssessmentRepository extends JpaRepository<FraudAssessment, UUID>, JpaSpecificationExecutor<FraudAssessment> {
    Optional<FraudAssessment> findByPaymentId(UUID paymentId);
    List<FraudAssessment> findByMerchantId(UUID merchantId);
    long countByMerchantIdAndReviewStatus(UUID merchantId, FraudAssessment.ReviewStatus status);
}
