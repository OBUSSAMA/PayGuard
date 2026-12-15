package dev.payguard.reconciliation;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SettlementRepository extends JpaRepository<Settlement, UUID> {
    org.springframework.data.domain.Page<Settlement> findByMerchantId(UUID merchantId, org.springframework.data.domain.Pageable pageable);
    List<Settlement> findByMerchantId(UUID merchantId);
}
