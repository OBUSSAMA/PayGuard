package dev.payguard.fraud;

import dev.payguard.common.ApiException;
import dev.payguard.common.PageResponse;
import dev.payguard.fraud.FraudDtos.*;
import dev.payguard.identity.AccountController;
import dev.payguard.identity.AuditLogRepository;
import dev.payguard.identity.AuditService;
import dev.payguard.payments.Payment;
import dev.payguard.payments.PaymentDtos.EventView;
import dev.payguard.payments.PaymentEventRepository;
import dev.payguard.payments.PaymentRepository;
import dev.payguard.payments.PaymentService;
import dev.payguard.security.AuthPrincipal;
import dev.payguard.security.CurrentUser;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The fraud review queue: list cases, show details, record the reviewer's decision (with full identity + audit). */
@Service
public class FraudReviewService {
    private final FraudAssessmentRepository assessments;
    private final PaymentRepository payments;
    private final PaymentEventRepository events;
    private final PaymentService paymentService;
    private final AuditService audit;
    private final AuditLogRepository auditLogs;

    public FraudReviewService(FraudAssessmentRepository assessments, PaymentRepository payments, PaymentEventRepository events,
                              PaymentService paymentService, AuditService audit, AuditLogRepository auditLogs) {
        this.assessments = assessments; this.payments = payments; this.events = events;
        this.paymentService = paymentService; this.audit = audit; this.auditLogs = auditLogs;
    }

    @Transactional(readOnly = true)
    public PageResponse<AssessmentView> list(int page, int size, FraudAssessment.Decision decision, String reviewStatus, Double minScore, Double maxScore) {
        UUID mid = CurrentUser.get().merchantId();
        Specification<FraudAssessment> spec = (root, cq, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            ps.add(cb.equal(root.get("merchantId"), mid));
            if (decision != null) ps.add(cb.equal(root.get("decision"), decision));
            if (reviewStatus != null && !reviewStatus.isBlank()) {
                if ("DECIDED".equals(reviewStatus))
                    ps.add(root.get("reviewStatus").in(FraudAssessment.ReviewStatus.APPROVED, FraudAssessment.ReviewStatus.BLOCKED));
                else ps.add(cb.equal(root.get("reviewStatus"), FraudAssessment.ReviewStatus.valueOf(reviewStatus)));
            }
            if (minScore != null) ps.add(cb.greaterThanOrEqualTo(root.get("score"), minScore));
            if (maxScore != null) ps.add(cb.lessThanOrEqualTo(root.get("score"), maxScore));
            return cb.and(ps.toArray(Predicate[]::new));
        };
        Page<FraudAssessment> result = assessments.findAll(spec, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "score").and(Sort.by(Sort.Direction.DESC, "createdAt"))));
        return PageResponse.of(result, a -> view(a, payments.findById(a.getPaymentId()).orElse(null), false));
    }

    @Transactional(readOnly = true)
    public AssessmentView get(UUID id) {
        FraudAssessment a = owned(id);
        return view(a, payments.findById(a.getPaymentId()).orElse(null), true);
    }

    @Transactional
    public AssessmentView decide(UUID id, ReviewChoice choice, String note) {
        AuthPrincipal me = CurrentUser.get();
        FraudAssessment a = owned(id);
        if (a.getReviewStatus() != FraudAssessment.ReviewStatus.PENDING) throw ApiException.conflict("This case was already reviewed");
        boolean approve = choice == ReviewChoice.APPROVE;
        a.setReviewStatus(approve ? FraudAssessment.ReviewStatus.APPROVED : FraudAssessment.ReviewStatus.BLOCKED);
        a.setReviewedBy(me.userId());
        a.setReviewedByName(me.name());
        a.setReviewedAt(Instant.now());
        a.setReviewNote(note);
        assessments.save(a);
        paymentService.applyReviewDecision(a.getPaymentId(), approve, me.name());
        audit.log("FRAUD_REVIEW_" + (approve ? "APPROVED" : "BLOCKED"), "FRAUD_ASSESSMENT", a.getId(),
                "Payment " + a.getPaymentId() + " score " + a.getScore() + (note == null || note.isBlank() ? "" : " - " + note));
        return view(a, payments.findById(a.getPaymentId()).orElse(null), true);
    }

    private FraudAssessment owned(UUID id) {
        UUID mid = CurrentUser.get().merchantId();
        return assessments.findById(id).filter(a -> a.getMerchantId().equals(mid)).orElseThrow(() -> ApiException.notFound("Assessment not found"));
    }

    private AssessmentView view(FraudAssessment a, Payment p, boolean detail) {
        List<EventView> timeline = null;
        List<dev.payguard.identity.IdentityDtos.AuditView> history = null;
        if (detail) {
            timeline = events.findByPaymentIdOrderByCreatedAtAsc(a.getPaymentId()).stream()
                    .map(e -> new EventView(e.getType(), e.getMessage(), e.getActorName(), e.getCreatedAt())).toList();
            history = auditLogs.findByMerchantIdAndEntityIdOrderByCreatedAtAsc(a.getMerchantId(), a.getId().toString()).stream()
                    .map(AccountController::auditView).toList();
        }
        List<String> reasons = a.getReasons() == null ? List.of() : Arrays.asList(a.getReasons().split(" \\| "));
        return new AssessmentView(a.getId(), a.getPaymentId(), p == null ? null : p.getReference(), p == null ? null : p.getAmount(),
                p == null ? null : p.getCurrency(), p == null ? null : p.getCustomerRef(), p == null ? null : p.getStatus().name(),
                a.getScore(), a.getDecision(), a.getModelVersion(), reasons, FraudScoringService.featuresMap(a), a.isCacheHit(),
                a.getReviewStatus(), a.getReviewedByName(), a.getReviewedAt(), a.getReviewNote(), a.getCreatedAt(), timeline, history);
    }
}
