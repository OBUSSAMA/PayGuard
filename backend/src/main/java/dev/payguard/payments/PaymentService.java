package dev.payguard.payments;

import dev.payguard.common.ApiException;
import dev.payguard.common.Hashing;
import dev.payguard.common.PageResponse;
import dev.payguard.fraud.FraudAssessment;
import dev.payguard.fraud.FraudAssessmentRepository;
import dev.payguard.fraud.FraudScoringService;
import dev.payguard.identity.AuditService;
import dev.payguard.identity.Merchant;
import dev.payguard.identity.MerchantRepository;
import dev.payguard.payments.PaymentDtos.*;
import dev.payguard.security.AuthPrincipal;
import dev.payguard.security.CurrentUser;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The payment lifecycle: create (idempotent) -> fraud check -> authorize / review / block -> capture / refund. */
@Service
public class PaymentService {
    private final PaymentRepository payments;
    private final PaymentEventRepository events;
    private final IdempotencyRecordRepository idem;
    private final IdempotencyLock lock;
    private final FraudScoringService fraud;
    private final FraudAssessmentRepository assessments;
    private final PaymentGateway gateway;
    private final MerchantRepository merchants;
    private final AuditService audit;
    private final ApplicationEventPublisher publisher;
    private final MeterRegistry meters;

    public PaymentService(PaymentRepository payments, PaymentEventRepository events, IdempotencyRecordRepository idem,
                          IdempotencyLock lock, FraudScoringService fraud, FraudAssessmentRepository assessments,
                          PaymentGateway gateway, MerchantRepository merchants, AuditService audit,
                          ApplicationEventPublisher publisher, MeterRegistry meters) {
        this.payments = payments; this.events = events; this.idem = idem; this.lock = lock; this.fraud = fraud;
        this.assessments = assessments; this.gateway = gateway; this.merchants = merchants; this.audit = audit;
        this.publisher = publisher; this.meters = meters;
    }

    // ------------------------------------------------------------------ create
    @Transactional
    public CreateResult create(CreatePaymentRequest req, String idemKey) {
        AuthPrincipal me = CurrentUser.get();
        if (idemKey == null || idemKey.isBlank() || idemKey.length() > 80) throw ApiException.badRequest("Idempotency-Key must be 1-80 characters");
        String hash = Hashing.sha256(req.amount().stripTrailingZeros().toPlainString() + "|" + req.currency() + "|"
                + (req.description() == null ? "" : req.description()) + "|" + req.customerRef());

        Optional<IdempotencyRecord> existing = idem.findByMerchantIdAndIdemKey(me.merchantId(), idemKey);
        if (existing.isPresent()) return replay(existing.get(), hash);

        Boolean acquired = lock.acquire(me.merchantId(), idemKey); // null = Redis down, the DB constraint protects us
        if (Boolean.FALSE.equals(acquired)) {
            existing = idem.findByMerchantIdAndIdemKey(me.merchantId(), idemKey);
            if (existing.isPresent()) return replay(existing.get(), hash);
            throw ApiException.conflict("A request with this Idempotency-Key is still being processed");
        }
        try {
            return new CreateResult(doCreate(req, idemKey, hash, me), false);
        } catch (RuntimeException e) {
            lock.release(me.merchantId(), idemKey);
            throw e;
        }
    }

    private PaymentView doCreate(CreatePaymentRequest req, String idemKey, String hash, AuthPrincipal me) {
        Merchant merchant = merchants.findById(me.merchantId()).orElseThrow();
        Payment p = new Payment();
        p.setMerchantId(me.merchantId());
        p.setCreatedBy(me.userId());
        p.setCreatedByName(me.name());
        p.setReference("PAY-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase());
        p.setAmount(req.amount());
        p.setCurrency(req.currency());
        p.setDescription(req.description());
        p.setCustomerRef(req.customerRef().trim());
        p.setIdempotencyKey(idemKey);
        p.setCorrelationId(MDC.get("correlationId"));
        p.setEnvironment(merchant.getEnvironment());
        p = payments.save(p);
        addEvent(p, "CREATED", "Payment request received", me.name());

        IdempotencyRecord rec = new IdempotencyRecord();
        rec.setMerchantId(me.merchantId());
        rec.setIdemKey(idemKey);
        rec.setRequestHash(hash);
        rec.setPaymentId(p.getId());
        idem.saveAndFlush(rec); // UNIQUE(merchant_id, idem_key): a concurrent duplicate fails here

        // Synchronous fraud check BEFORE any money moves.
        FraudAssessment a = fraud.assess(p);
        p.setFraudScore(a.getScore());
        p.setFraudDecision(a.getDecision());
        p.setFraudAssessmentId(a.getId());
        addEvent(p, "FRAUD_SCORED", String.format("Risk score %.2f -> %s (model %s)", a.getScore(), a.getDecision(), a.getModelVersion()), "fraud-engine");

        switch (a.getDecision()) {
            case APPROVE -> authorize(p, me.name());
            case REVIEW -> {
                p.setStatus(Payment.Status.PENDING);
                addEvent(p, "REVIEW_REQUIRED", "Sent to the fraud review queue", "fraud-engine");
                publish("FRAUD_REVIEW_REQUIRED", p, "Risk score " + a.getScore() + ": " + a.getReasons());
            }
            case BLOCK -> {
                p.setStatus(Payment.Status.FAILED);
                p.setFailureReason("Blocked by the fraud engine (score " + a.getScore() + ")");
                addEvent(p, "FRAUD_BLOCKED", "Rejected: " + a.getReasons(), "fraud-engine");
                publish("FRAUD_BLOCKED", p, "Risk score " + a.getScore() + ": " + a.getReasons());
            }
        }
        p.setUpdatedAt(Instant.now());
        payments.save(p);
        meters.counter("payguard.payments.created", "status", p.getStatus().name()).increment();
        audit.log("PAYMENT_CREATED", "PAYMENT", p.getId(), p.getReference() + " " + p.getAmount() + " " + p.getCurrency() + " -> " + p.getStatus());
        return view(p, merchant, true);
    }

    private CreateResult replay(IdempotencyRecord rec, String hash) {
        if (!rec.getRequestHash().equals(hash)) throw ApiException.unprocessable("This Idempotency-Key was already used with a different request");
        Payment p = payments.findById(rec.getPaymentId()).orElseThrow();
        return new CreateResult(view(p, merchants.findById(p.getMerchantId()).orElseThrow(), true), true);
    }

    /** Calls the gateway. A decline marks the payment FAILED instead of throwing. */
    private void authorize(Payment p, String actor) {
        try {
            p.setGatewayRef(gateway.authorize(p));
            p.setStatus(Payment.Status.AUTHORIZED);
            addEvent(p, "AUTHORIZED", "Authorized by the gateway (" + p.getGatewayRef() + ")", actor);
            publish("PAYMENT_AUTHORIZED", p, "Payment authorized");
        } catch (PaymentGateway.GatewayDeclinedException e) {
            p.setStatus(Payment.Status.FAILED);
            p.setFailureReason(e.getMessage());
            addEvent(p, "DECLINED", e.getMessage(), "gateway");
            publish("PAYMENT_FAILED", p, e.getMessage());
        }
    }

    // ------------------------------------------------------------------ fraud review outcome
    @Transactional
    public void applyReviewDecision(UUID paymentId, boolean approve, String reviewerName) {
        Payment p = payments.findById(paymentId).orElseThrow(() -> ApiException.notFound("Payment not found"));
        if (p.getStatus() != Payment.Status.PENDING) throw ApiException.conflict("Payment is not waiting for review");
        p.setReviewedByName(reviewerName);
        if (approve) {
            addEvent(p, "REVIEW_APPROVED", "Approved by " + reviewerName, reviewerName);
            authorize(p, reviewerName);
        } else {
            p.setStatus(Payment.Status.FAILED);
            p.setFailureReason("Blocked by fraud reviewer " + reviewerName);
            addEvent(p, "REVIEW_BLOCKED", "Blocked by " + reviewerName, reviewerName);
            publish("PAYMENT_FAILED", p, "Blocked after manual fraud review");
        }
        p.setUpdatedAt(Instant.now());
        payments.save(p);
    }

    // ------------------------------------------------------------------ refund / cancel / capture
    @Transactional
    public PaymentView refund(UUID id) {
        Payment p = owned(id);
        if (p.getStatus() != Payment.Status.CAPTURED) throw ApiException.conflict("Only captured payments can be refunded");
        gateway.refund(p);
        move(p, Payment.Status.REFUNDED, "REFUNDED", "Refunded to the customer");
        publish("PAYMENT_REFUNDED", p, "Payment refunded");
        audit.log("PAYMENT_REFUNDED", "PAYMENT", p.getId(), p.getReference());
        return view(p, true);
    }

    @Transactional
    public PaymentView cancel(UUID id) {
        Payment p = owned(id);
        if (p.getStatus() != Payment.Status.PENDING && p.getStatus() != Payment.Status.AUTHORIZED)
            throw ApiException.conflict("Only pending or authorized payments can be cancelled");
        move(p, Payment.Status.CANCELLED, "CANCELLED", "Cancelled by " + CurrentUser.get().name());
        audit.log("PAYMENT_CANCELLED", "PAYMENT", p.getId(), p.getReference());
        return view(p, true);
    }

    /** Called by the webhook handler when the gateway reports a final result. */
    @Transactional
    public void applyGatewayResult(UUID paymentId, boolean succeeded) {
        Payment p = payments.findById(paymentId).orElseThrow(() -> ApiException.notFound("Payment not found"));
        if (succeeded && p.getStatus() == Payment.Status.AUTHORIZED) {
            move(p, Payment.Status.CAPTURED, "CAPTURED", "Funds captured (gateway webhook)");
            publish("PAYMENT_CAPTURED", p, "Payment captured");
        } else if (!succeeded && (p.getStatus() == Payment.Status.AUTHORIZED || p.getStatus() == Payment.Status.PENDING)) {
            p.setFailureReason("Gateway reported a failure");
            move(p, Payment.Status.FAILED, "FAILED", "Gateway reported a failure (webhook)");
            publish("PAYMENT_FAILED", p, "Gateway reported a failure");
        }
    }

    // ------------------------------------------------------------------ queries
    @Transactional(readOnly = true)
    public PageResponse<PaymentView> search(int page, int size, Payment.Status status, FraudAssessment.Decision decision, String q) {
        UUID mid = CurrentUser.get().merchantId();
        Specification<Payment> spec = (root, cq, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            ps.add(cb.equal(root.get("merchantId"), mid));
            if (status != null) ps.add(cb.equal(root.get("status"), status));
            if (decision != null) ps.add(cb.equal(root.get("fraudDecision"), decision));
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase() + "%";
                ps.add(cb.or(cb.like(cb.lower(root.get("reference")), like), cb.like(cb.lower(root.get("customerRef")), like),
                        cb.like(cb.lower(root.get("description")), like)));
            }
            return cb.and(ps.toArray(Predicate[]::new));
        };
        Page<Payment> result = payments.findAll(spec, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "createdAt")));
        Merchant m = merchants.findById(mid).orElseThrow();
        return PageResponse.of(result, p -> view(p, m, false));
    }

    @Transactional(readOnly = true)
    public PaymentView get(UUID id) {
        return view(owned(id), true);
    }

    public Payment owned(UUID id) {
        UUID mid = CurrentUser.get().merchantId();
        return payments.findById(id).filter(p -> p.getMerchantId().equals(mid)).orElseThrow(() -> ApiException.notFound("Payment not found"));
    }

    // ------------------------------------------------------------------ helpers
    private void move(Payment p, Payment.Status to, String type, String message) {
        p.setStatus(to);
        p.setUpdatedAt(Instant.now());
        payments.save(p);
        addEvent(p, type, message, CurrentUser.find().map(AuthPrincipal::name).orElse("system"));
    }

    private void addEvent(Payment p, String type, String message, String actor) {
        PaymentEvent e = new PaymentEvent();
        e.setPaymentId(p.getId());
        e.setType(type);
        e.setMessage(message);
        e.setActorName(actor);
        events.save(e);
    }

    private void publish(String type, Payment p, String message) {
        publisher.publishEvent(new DomainEvent(type, p.getMerchantId(), p.getId(), p.getReference(), message));
    }

    private PaymentView view(Payment p, boolean withEvents) {
        return view(p, merchants.findById(p.getMerchantId()).orElseThrow(), withEvents);
    }

    public PaymentView view(Payment p, Merchant m, boolean withEvents) {
        List<EventView> evs = withEvents
                ? events.findByPaymentIdOrderByCreatedAtAsc(p.getId()).stream().map(e -> new EventView(e.getType(), e.getMessage(), e.getActorName(), e.getCreatedAt())).toList()
                : null;
        return new PaymentView(p.getId(), p.getReference(), m.getId(), m.getName(), m.shortId(), p.getAmount(), p.getCurrency(),
                p.getDescription(), p.getCustomerRef(), p.getStatus(), p.getFailureReason(), p.getFraudScore(), p.getFraudDecision(),
                p.getFraudAssessmentId(), p.getCreatedByName(), p.getReviewedByName(), p.getGatewayRef(), p.getIdempotencyKey(),
                p.getCorrelationId(), p.getEnvironment().name(), p.getCreatedAt(), p.getUpdatedAt(), evs);
    }
}
