package dev.payguard.fraud;

import dev.payguard.common.PageResponse;
import dev.payguard.fraud.FraudDtos.*;
import dev.payguard.fraud.FraudModel.Features;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/fraud")
public class FraudController {
    private final FraudScoringService scoring;
    private final FraudReviewService review;

    public FraudController(FraudScoringService scoring, FraudReviewService review) {
        this.scoring = scoring; this.review = review;
    }

    /** Stateless scoring API ("what-if"): nothing is saved. */
    @PostMapping("/score")
    public ScoreResponse score(@Valid @RequestBody ScoreRequest r) {
        var res = scoring.score(new Features(r.amount().doubleValue(), r.hourOfDay(), r.velocity1h()));
        return new ScoreResponse(res.score(), res.decision(), res.modelVersion(), res.reasons(), res.cacheHit());
    }

    @GetMapping("/model")
    public ModelInfo model() {
        var m = scoring.model();
        return new ModelInfo(m.version(), m.algorithm(), m.trainedAt(), m.trainingNote(), m.weights(),
                List.of("0.00-0.29 APPROVE", "0.30-0.69 REVIEW", "0.70-1.00 BLOCK"));
    }

    @GetMapping("/assessments")
    public PageResponse<AssessmentView> assessments(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "15") int size,
                                                    @RequestParam(required = false) FraudAssessment.Decision decision,
                                                    @RequestParam(required = false) String reviewStatus,
                                                    @RequestParam(required = false) Double minScore,
                                                    @RequestParam(required = false) Double maxScore) {
        return review.list(page, size, decision, reviewStatus, minScore, maxScore);
    }

    @GetMapping("/assessments/{id}")
    public AssessmentView assessment(@PathVariable UUID id) { return review.get(id); }

    @GetMapping("/review-queue")
    public PageResponse<AssessmentView> queue(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "15") int size) {
        return review.list(page, size, null, "PENDING", null, null);
    }

    @PostMapping("/review-queue/{id}/decision")
    @PreAuthorize("hasAnyRole('FRAUD_REVIEWER','MERCHANT_ADMIN','PLATFORM_ADMIN')")
    public AssessmentView decide(@PathVariable UUID id, @Valid @RequestBody ReviewDecisionRequest r) {
        return review.decide(id, r.decision(), r.note());
    }
}
