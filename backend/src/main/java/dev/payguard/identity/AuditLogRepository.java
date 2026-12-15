package dev.payguard.identity;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID>, JpaSpecificationExecutor<AuditLog> {
    List<AuditLog> findByMerchantIdOrderByCreatedAtDesc(UUID merchantId, Pageable pageable);
    List<AuditLog> findByMerchantIdAndEntityIdOrderByCreatedAtAsc(UUID merchantId, String entityId);
}
