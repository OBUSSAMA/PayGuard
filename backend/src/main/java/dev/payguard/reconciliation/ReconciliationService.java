package dev.payguard.reconciliation;

import dev.payguard.identity.AuditService;
import dev.payguard.identity.Merchant;
import dev.payguard.identity.MerchantRepository;
import dev.payguard.payments.DomainEvent;
import dev.payguard.payments.Payment;
import dev.payguard.payments.PaymentRepository;
import dev.payguard.reconciliation.ReconciliationRecord.Status;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Matches captured payments with the processor's settlement report.
 * The processor report is SIMULATED and deterministic (based on the payment id) so the demo always shows all three outcomes:
 *   ~1 in 13 payments is missing from the report  -> UNMATCHED
 *   ~1 in 7  payments is paid 1.00 short          -> DISCREPANCY
 *   everything else                                -> MATCHED
 */
@Service
public class ReconciliationService {
    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

    public record Summary(int settlementsCreated, int matched, int discrepancies, int unmatched) { }

    private final PaymentRepository payments;
    private final SettlementRepository settlements;
    private final ReconciliationRecordRepository records;
    private final MerchantRepository merchants;
    private final ApplicationEventPublisher publisher;
    private final AuditService audit;

    public ReconciliationService(PaymentRepository payments, SettlementRepository settlements, ReconciliationRecordRepository records,
                                 MerchantRepository merchants, ApplicationEventPublisher publisher, AuditService audit) {
        this.payments = payments; this.settlements = settlements; this.records = records;
        this.merchants = merchants; this.publisher = publisher; this.audit = audit;
    }

    /** Runs every night at 02:00 for every merchant. */
    @Scheduled(cron = "0 0 2 * * *")
    public void nightlyRun() {
        for (Merchant m : merchants.findAll()) {
            try {
                run(m.getId(), false);
            } catch (Exception e) {
                log.error("Nightly reconciliation failed for merchant {}", m.getId(), e);
            }
        }
    }

    @Transactional
    public Summary run(UUID merchantId, boolean notify) {
        List<Payment> open = payments.findUnreconciledCaptured(merchantId);
        Map<String, List<Payment>> groups = new LinkedHashMap<>();
        for (Payment p : open) {
            LocalDate day = p.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate();
            groups.computeIfAbsent(p.getCurrency() + "|" + day, k -> new ArrayList<>()).add(p);
        }
        int created = 0, matched = 0, discrepancies = 0, unmatched = 0;
        for (var entry : groups.entrySet()) {
            String[] key = entry.getKey().split("\\|");
            List<Payment> group = entry.getValue();
            Settlement s = new Settlement();
            s.setMerchantId(merchantId);
            s.setCurrency(key[0]);
            s.setSettlementDate(LocalDate.parse(key[1]).plusDays(1));
            s.setReference("STL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            s.setGrossAmount(BigDecimal.ZERO);
            s.setFeeAmount(BigDecimal.ZERO);
            s.setNetAmount(BigDecimal.ZERO);
            s = settlements.save(s);

            BigDecimal gross = BigDecimal.ZERO;
            int reported = 0;
            for (Payment p : group) {
                int h = Math.abs(p.getId().hashCode());
                ReconciliationRecord r = new ReconciliationRecord();
                r.setMerchantId(merchantId);
                r.setPaymentId(p.getId());
                r.setExpectedAmount(p.getAmount());
                if (h % 13 == 0) { // missing from the processor report
                    r.setStatus(Status.UNMATCHED);
                    r.setDifference(p.getAmount());
                    r.setNote("Not found in the processor settlement report (simulated)");
                    unmatched++;
                } else {
                    boolean short1 = h % 7 == 0 && p.getAmount().compareTo(BigDecimal.TEN) > 0;
                    BigDecimal actual = short1 ? p.getAmount().subtract(BigDecimal.ONE) : p.getAmount();
                    r.setSettlementId(s.getId());
                    r.setActualAmount(actual);
                    r.setDifference(p.getAmount().subtract(actual));
                    r.setStatus(short1 ? Status.DISCREPANCY : Status.MATCHED);
                    r.setNote(short1 ? "Processor paid 1.00 less than expected" : null);
                    gross = gross.add(actual);
                    reported++;
                    if (short1) discrepancies++; else matched++;
                }
                records.save(r);
            }
            if (reported == 0) { // nothing was reported for this group: no settlement
                settlements.delete(s);
                continue;
            }
            BigDecimal fee = gross.multiply(new BigDecimal("0.029")).add(new BigDecimal("0.30").multiply(BigDecimal.valueOf(reported))).setScale(2, RoundingMode.HALF_UP);
            s.setGrossAmount(gross);
            s.setFeeAmount(fee);
            s.setNetAmount(gross.subtract(fee));
            s.setPaymentCount(reported);
            settlements.save(s);
            created++;
            if (notify) publisher.publishEvent(new DomainEvent("SETTLEMENT_CREATED", merchantId, null, s.getReference(),
                    "Settlement of " + s.getNetAmount() + " " + s.getCurrency() + " for " + reported + " payments"));
        }
        if (notify && (discrepancies + unmatched) > 0) {
            publisher.publishEvent(new DomainEvent("RECONCILIATION_DISCREPANCY", merchantId, null, null,
                    discrepancies + " discrepancies and " + unmatched + " unmatched payments need attention"));
        }
        if (notify) audit.log("RECONCILIATION_RUN", "MERCHANT", merchantId, created + " settlements, " + matched + " matched, " + discrepancies + " discrepancies, " + unmatched + " unmatched");
        return new Summary(created, matched, discrepancies, unmatched);
    }
}
