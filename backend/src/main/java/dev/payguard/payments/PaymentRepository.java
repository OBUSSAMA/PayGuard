package dev.payguard.payments;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, UUID>, JpaSpecificationExecutor<Payment> {
    long countByMerchantId(UUID merchantId);
    long countByMerchantIdAndCustomerRefAndCreatedAtAfter(UUID merchantId, String customerRef, Instant after);
    List<Payment> findByMerchantIdAndCreatedAtAfter(UUID merchantId, Instant after);
    List<Payment> findByMerchantId(UUID merchantId);
    List<Payment> findByIdIn(Collection<UUID> ids);

    @Query("select p from Payment p where p.merchantId = :mid and p.status = :status "
         + "and not exists (select 1 from ReconciliationRecord r where r.paymentId = p.id)")
    List<Payment> findUnreconciled(@Param("mid") UUID merchantId, @Param("status") Payment.Status status);

    /** Captured payments that were never reconciled. */
    default List<Payment> findUnreconciledCaptured(UUID merchantId) {
        return findUnreconciled(merchantId, Payment.Status.CAPTURED);
    }
}
