package dev.payguard.dashboard;

import dev.payguard.fraud.FraudAssessment;
import dev.payguard.fraud.FraudAssessmentRepository;
import dev.payguard.identity.AccountController;
import dev.payguard.identity.AuditLogRepository;
import dev.payguard.identity.IdentityDtos.AuditView;
import dev.payguard.payments.Payment;
import dev.payguard.payments.PaymentRepository;
import dev.payguard.reconciliation.ReconciliationRecord.Status;
import dev.payguard.reconciliation.ReconciliationRecordRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aggregations for the dashboard. They are computed in memory from the merchant's last 30 days,
 * which is fine for a demo; a real system would use SQL aggregates or a read model.
 */
@Service
public class DashboardService {
    public record DayPoint(String date, long count, double volume) { }
    public record Slice(String name, long count) { }
    public record Summary(long totalPayments, double volumeUsd, double approvalRate, double reviewRate, double blockRate,
                          long pendingReviews, long matched, long unmatched, long discrepancies,
                          List<DayPoint> paymentsOverTime, List<Slice> decisions, List<Slice> riskBands,
                          List<Slice> statuses, List<AuditView> recentActivity) { }

    // Indicative static rates, only to add up volume in one currency on the dashboard.
    private static final Map<String, Double> TO_USD = Map.of("USD", 1.0, "EUR", 1.08, "GBP", 1.27, "MAD", 0.10);

    private final PaymentRepository payments;
    private final FraudAssessmentRepository assessments;
    private final ReconciliationRecordRepository recon;
    private final AuditLogRepository audit;

    public DashboardService(PaymentRepository payments, FraudAssessmentRepository assessments,
                            ReconciliationRecordRepository recon, AuditLogRepository audit) {
        this.payments = payments; this.assessments = assessments; this.recon = recon; this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Summary summary(UUID mid) {
        long total = payments.countByMerchantId(mid);
        List<Payment> recent = payments.findByMerchantIdAndCreatedAtAfter(mid, Instant.now().minus(30, ChronoUnit.DAYS));
        List<FraudAssessment> all = assessments.findByMerchantId(mid);

        double volume = recent.stream()
                .filter(p -> p.getStatus() == Payment.Status.CAPTURED || p.getStatus() == Payment.Status.AUTHORIZED)
                .mapToDouble(p -> p.getAmount().doubleValue() * TO_USD.getOrDefault(p.getCurrency(), 1.0)).sum();

        double n = Math.max(all.size(), 1);
        double approve = all.stream().filter(a -> a.getDecision() == FraudAssessment.Decision.APPROVE).count() / n;
        double review = all.stream().filter(a -> a.getDecision() == FraudAssessment.Decision.REVIEW).count() / n;
        double block = all.stream().filter(a -> a.getDecision() == FraudAssessment.Decision.BLOCK).count() / n;

        // payments per day, last 14 days (days without payments show as 0)
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Map<LocalDate, List<Payment>> byDay = recent.stream().collect(Collectors.groupingBy(p -> p.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate()));
        List<DayPoint> series = new ArrayList<>();
        for (int i = 13; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            List<Payment> ps = byDay.getOrDefault(d, List.of());
            double vol = ps.stream().mapToDouble(p -> p.getAmount().doubleValue() * TO_USD.getOrDefault(p.getCurrency(), 1.0)).sum();
            series.add(new DayPoint(d.toString(), ps.size(), Math.round(vol * 100) / 100.0));
        }

        List<Slice> decisions = Arrays.stream(FraudAssessment.Decision.values())
                .map(d -> new Slice(d.name(), all.stream().filter(a -> a.getDecision() == d).count())).toList();

        String[] labels = {"0.0-0.2", "0.2-0.4", "0.4-0.6", "0.6-0.8", "0.8-1.0"};
        long[] buckets = new long[5];
        for (FraudAssessment a : all) buckets[Math.min(4, (int) (a.getScore() * 5))]++;
        List<Slice> bands = new ArrayList<>();
        for (int i = 0; i < 5; i++) bands.add(new Slice(labels[i], buckets[i]));

        List<Slice> statuses = Arrays.stream(Payment.Status.values())
                .map(s -> new Slice(s.name(), recent.stream().filter(p -> p.getStatus() == s).count()))
                .filter(s -> s.count() > 0).toList();

        List<AuditView> activity = audit.findByMerchantIdOrderByCreatedAtDesc(mid, PageRequest.of(0, 8)).stream().map(AccountController::auditView).toList();

        return new Summary(total, Math.round(volume * 100) / 100.0, approve, review, block,
                assessments.countByMerchantIdAndReviewStatus(mid, FraudAssessment.ReviewStatus.PENDING),
                recon.countByMerchantIdAndStatus(mid, Status.MATCHED), recon.countByMerchantIdAndStatus(mid, Status.UNMATCHED),
                recon.countByMerchantIdAndStatus(mid, Status.DISCREPANCY), series, decisions, bands, statuses, activity);
    }
}
