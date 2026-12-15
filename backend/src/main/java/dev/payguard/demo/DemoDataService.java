package dev.payguard.demo;

import dev.payguard.fraud.FraudAssessment;
import dev.payguard.fraud.FraudAssessment.Decision;
import dev.payguard.fraud.FraudModel.Features;
import dev.payguard.fraud.FraudScoringService;
import dev.payguard.identity.Merchant;
import dev.payguard.identity.MerchantRepository;
import dev.payguard.payments.Payment;
import dev.payguard.payments.PaymentEvent;
import dev.payguard.payments.PaymentEventRepository;
import dev.payguard.payments.PaymentRepository;
import dev.payguard.reconciliation.ReconciliationService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Random;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates realistic SYNTHETIC payments (last 14 days) so a fresh account is not empty.
 * They go through the real scoring model, so the dashboard, review queue and reconciliation all have data.
 */
@Service
public class DemoDataService {
    private static final String[] CUSTOMERS = {"cus_amina", "cus_youssef", "cus_lina", "cus_omar", "cus_sara", "cus_karim",
            "cus_nadia", "cus_hamza", "cus_ines", "cus_adam", "cus_rania", "cus_ziad", "cus_maya", "cus_ilyes"};
    private static final String[] CURRENCIES = {"USD", "USD", "USD", "EUR", "EUR", "GBP", "MAD"};
    private static final String[] ITEMS = {"Online order", "Subscription renewal", "Gift card", "Hotel booking", "Electronics", "Food delivery", "Course purchase"};

    private final PaymentRepository payments;
    private final PaymentEventRepository events;
    private final FraudScoringService fraud;
    private final MerchantRepository merchants;
    private final ReconciliationService reconciliation;

    public DemoDataService(PaymentRepository payments, PaymentEventRepository events, FraudScoringService fraud,
                           MerchantRepository merchants, ReconciliationService reconciliation) {
        this.payments = payments; this.events = events; this.fraud = fraud; this.merchants = merchants; this.reconciliation = reconciliation;
    }

    @Transactional
    public int seed(UUID merchantId, String createdByName, int count) {
        Merchant m = merchants.findById(merchantId).orElseThrow();
        Random rnd = new Random();
        Instant now = Instant.now();
        for (int i = 0; i < count; i++) {
            double r = rnd.nextDouble();
            double amount; int hour; int velocity;
            if (r < 0.78) { amount = 8 + rnd.nextDouble() * 520; hour = 8 + rnd.nextInt(14); velocity = rnd.nextInt(10) < 8 ? 0 : 1; }
            else if (r < 0.92) { amount = 700 + rnd.nextDouble() * 2800; hour = rnd.nextInt(10) < 3 ? rnd.nextInt(6) : 8 + rnd.nextInt(14); velocity = rnd.nextInt(3); }
            else { amount = 2500 + rnd.nextDouble() * 6500; hour = rnd.nextInt(6); velocity = 1 + rnd.nextInt(5); }

            Instant when = now.minus(rnd.nextInt(14), ChronoUnit.DAYS).truncatedTo(ChronoUnit.DAYS).plus(hour, ChronoUnit.HOURS).plus(rnd.nextInt(59), ChronoUnit.MINUTES);
            if (when.isAfter(now)) when = now.minus(rnd.nextInt(50) + 5, ChronoUnit.MINUTES);

            Payment p = new Payment();
            p.setMerchantId(merchantId);
            p.setCreatedByName(createdByName);
            p.setReference("PAY-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase());
            p.setAmount(BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP));
            if (p.getAmount().remainder(BigDecimal.ONE).movePointRight(2).intValue() == 13) p.setAmount(p.getAmount().add(new BigDecimal("0.01")));
            p.setCurrency(CURRENCIES[rnd.nextInt(CURRENCIES.length)]);
            p.setDescription(ITEMS[rnd.nextInt(ITEMS.length)]);
            p.setCustomerRef(CUSTOMERS[rnd.nextInt(CUSTOMERS.length)]);
            p.setEnvironment(m.getEnvironment());
            p.setCorrelationId(UUID.randomUUID().toString());
            p.setIdempotencyKey("seed-" + UUID.randomUUID());
            p.setGatewayRef("pi_sim_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20));
            p.setCreatedAt(when);
            p.setUpdatedAt(when.plus(2, ChronoUnit.MINUTES));
            p = payments.save(p);
            event(p, "CREATED", "Payment request received", createdByName, when);

            FraudAssessment a = fraud.assess(p, new Features(p.getAmount().doubleValue(), hour, velocity));
            p.setFraudScore(a.getScore());
            p.setFraudDecision(a.getDecision());
            p.setFraudAssessmentId(a.getId());
            event(p, "FRAUD_SCORED", String.format("Risk score %.2f -> %s (model %s)", a.getScore(), a.getDecision(), a.getModelVersion()), "fraud-engine", when.plusSeconds(1));

            double outcome = rnd.nextDouble();
            if (a.getDecision() == Decision.APPROVE) {
                event(p, "AUTHORIZED", "Authorized by the gateway", "gateway", when.plusSeconds(2));
                if (outcome < 0.07) { p.setStatus(Payment.Status.AUTHORIZED); }
                else if (outcome < 0.12) { p.setStatus(Payment.Status.FAILED); p.setFailureReason("Card declined by issuer (simulated)"); event(p, "DECLINED", "Card declined by issuer (simulated)", "gateway", when.plusSeconds(3)); }
                else {
                    event(p, "CAPTURED", "Funds captured (gateway webhook)", "gateway", when.plus(1, ChronoUnit.MINUTES));
                    if (outcome > 0.95) { p.setStatus(Payment.Status.REFUNDED); event(p, "REFUNDED", "Refunded to the customer", createdByName, when.plus(2, ChronoUnit.HOURS)); }
                    else p.setStatus(Payment.Status.CAPTURED);
                }
            } else if (a.getDecision() == Decision.REVIEW) {
                event(p, "REVIEW_REQUIRED", "Sent to the fraud review queue", "fraud-engine", when.plusSeconds(2));
                if (outcome < 0.35) { // already decided by a reviewer
                    boolean ok = outcome < 0.22;
                    a.setReviewStatus(ok ? FraudAssessment.ReviewStatus.APPROVED : FraudAssessment.ReviewStatus.BLOCKED);
                    a.setReviewedByName("Rania Fraud-Reviewer");
                    a.setReviewedAt(when.plus(3, ChronoUnit.HOURS));
                    a.setReviewNote(ok ? "Known customer, amount consistent with history" : "Pattern matches card-testing behaviour");
                    p.setReviewedByName("Rania Fraud-Reviewer");
                    p.setStatus(ok ? Payment.Status.CAPTURED : Payment.Status.FAILED);
                    if (!ok) p.setFailureReason("Blocked by fraud reviewer Rania Fraud-Reviewer");
                    event(p, ok ? "REVIEW_APPROVED" : "REVIEW_BLOCKED", (ok ? "Approved" : "Blocked") + " by Rania Fraud-Reviewer", "Rania Fraud-Reviewer", when.plus(3, ChronoUnit.HOURS));
                    if (ok) event(p, "CAPTURED", "Funds captured (gateway webhook)", "gateway", when.plus(4, ChronoUnit.HOURS));
                } else p.setStatus(Payment.Status.PENDING);
            } else {
                p.setStatus(Payment.Status.FAILED);
                p.setFailureReason("Blocked by the fraud engine (score " + a.getScore() + ")");
                event(p, "FRAUD_BLOCKED", "Rejected: " + a.getReasons(), "fraud-engine", when.plusSeconds(2));
            }
            payments.save(p);
        }
        reconciliation.run(merchantId, false);
        return count;
    }

    private void event(Payment p, String type, String message, String actor, Instant at) {
        PaymentEvent e = new PaymentEvent();
        e.setPaymentId(p.getId());
        e.setType(type);
        e.setMessage(message);
        e.setActorName(actor);
        e.setCreatedAt(at);
        events.save(e);
    }
}
