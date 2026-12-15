package dev.payguard.reconciliation;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ReconciliationRecordRepository extends JpaRepository<ReconciliationRecord, UUID>, JpaSpecificationExecutor<ReconciliationRecord> {
    List<ReconciliationRecord> findBySettlementId(UUID settlementId);
    long countByMerchantIdAndStatus(UUID merchantId, ReconciliationRecord.Status status);
}
