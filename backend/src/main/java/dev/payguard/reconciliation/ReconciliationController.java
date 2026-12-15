package dev.payguard.reconciliation;

import dev.payguard.common.ApiException;
import dev.payguard.common.PageResponse;
import dev.payguard.payments.Payment;
import dev.payguard.payments.PaymentRepository;
import dev.payguard.reconciliation.ReconciliationRecord.Status;
import dev.payguard.security.CurrentUser;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ReconciliationController {
    public record SettlementView(UUID id, String reference, String currency, LocalDate settlementDate, BigDecimal grossAmount,
                                 BigDecimal feeAmount, BigDecimal netAmount, int paymentCount, Instant createdAt) { }

    public record RecordView(UUID id, UUID settlementId, String settlementReference, UUID paymentId, String paymentReference,
                             String customerRef, String currency, Status status, BigDecimal expectedAmount, BigDecimal actualAmount,
                             BigDecimal difference, String note, Instant createdAt) { }

    public record SettlementDetail(SettlementView settlement, List<RecordView> records) { }

    public record Counts(long matched, long unmatched, long discrepancy) { }

    private final SettlementRepository settlements;
    private final ReconciliationRecordRepository records;
    private final PaymentRepository payments;
    private final ReconciliationService service;

    public ReconciliationController(SettlementRepository settlements, ReconciliationRecordRepository records,
                                    PaymentRepository payments, ReconciliationService service) {
        this.settlements = settlements; this.records = records; this.payments = payments; this.service = service;
    }

    @GetMapping("/settlements")
    public PageResponse<SettlementView> settlements(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "12") int size) {
        var res = settlements.findByMerchantId(CurrentUser.get().merchantId(),
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50), Sort.by(Sort.Direction.DESC, "settlementDate", "createdAt")));
        return PageResponse.of(res, ReconciliationController::view);
    }

    @GetMapping("/settlements/{id}")
    public SettlementDetail settlement(@PathVariable UUID id) {
        Settlement s = settlements.findById(id).filter(x -> x.getMerchantId().equals(CurrentUser.get().merchantId()))
                .orElseThrow(() -> ApiException.notFound("Settlement not found"));
        return new SettlementDetail(view(s), records.findBySettlementId(id).stream().map(r -> view(r, s, null)).toList());
    }

    @GetMapping("/reconciliation")
    public PageResponse<RecordView> reconciliation(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "15") int size,
                                                   @RequestParam(required = false) Status status) {
        UUID mid = CurrentUser.get().merchantId();
        Specification<ReconciliationRecord> spec = (root, cq, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            ps.add(cb.equal(root.get("merchantId"), mid));
            if (status != null) ps.add(cb.equal(root.get("status"), status));
            return cb.and(ps.toArray(Predicate[]::new));
        };
        var res = records.findAll(spec, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "createdAt")));
        Map<UUID, Payment> pmap = new java.util.HashMap<>();
        payments.findByIdIn(res.getContent().stream().map(ReconciliationRecord::getPaymentId).toList()).forEach(p -> pmap.put(p.getId(), p));
        Map<UUID, Settlement> smap = new java.util.HashMap<>();
        settlements.findAllById(res.getContent().stream().map(ReconciliationRecord::getSettlementId).filter(java.util.Objects::nonNull).toList())
                .forEach(s -> smap.put(s.getId(), s));
        return PageResponse.of(res, r -> view(r, smap.get(r.getSettlementId()), pmap.get(r.getPaymentId())));
    }

    @GetMapping("/reconciliation/{id}")
    public RecordView record(@PathVariable UUID id) {
        ReconciliationRecord r = records.findById(id).filter(x -> x.getMerchantId().equals(CurrentUser.get().merchantId()))
                .orElseThrow(() -> ApiException.notFound("Record not found"));
        Settlement s = r.getSettlementId() == null ? null : settlements.findById(r.getSettlementId()).orElse(null);
        return view(r, s, payments.findById(r.getPaymentId()).orElse(null));
    }

    @GetMapping("/reconciliation/counts")
    public Counts counts() {
        UUID mid = CurrentUser.get().merchantId();
        return new Counts(records.countByMerchantIdAndStatus(mid, Status.MATCHED), records.countByMerchantIdAndStatus(mid, Status.UNMATCHED),
                records.countByMerchantIdAndStatus(mid, Status.DISCREPANCY));
    }

    @PostMapping("/reconciliation/run")
    @PreAuthorize("hasAnyRole('MERCHANT_ADMIN','MERCHANT_ANALYST','PLATFORM_ADMIN')")
    public ReconciliationService.Summary run() {
        return service.run(CurrentUser.get().merchantId(), true);
    }

    private static SettlementView view(Settlement s) {
        return new SettlementView(s.getId(), s.getReference(), s.getCurrency(), s.getSettlementDate(), s.getGrossAmount(),
                s.getFeeAmount(), s.getNetAmount(), s.getPaymentCount(), s.getCreatedAt());
    }

    private static RecordView view(ReconciliationRecord r, Settlement s, Payment p) {
        return new RecordView(r.getId(), r.getSettlementId(), s == null ? null : s.getReference(), r.getPaymentId(),
                p == null ? null : p.getReference(), p == null ? null : p.getCustomerRef(), p == null ? null : p.getCurrency(),
                r.getStatus(), r.getExpectedAmount(), r.getActualAmount(), r.getDifference(), r.getNote(), r.getCreatedAt());
    }
}
