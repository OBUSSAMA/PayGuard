package dev.payguard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.payguard.fraud.FraudAssessment.Decision;
import dev.payguard.fraud.FraudModel;
import dev.payguard.fraud.FraudModel.Features;
import org.junit.jupiter.api.Test;

class FraudModelTest {
    private final FraudModel model = new FraudModel(new ObjectMapper());

    private Decision decisionFor(double amount, int hour, int velocity) {
        return Decision.fromScore(model.score(new Features(amount, hour, velocity)).score());
    }

    @Test
    void smallDaytimePaymentIsApproved() {
        assertEquals(Decision.APPROVE, decisionFor(25, 14, 0));
    }

    @Test
    void largeDaytimePaymentGoesToReview() {
        assertEquals(Decision.REVIEW, decisionFor(1500, 14, 0));
    }

    @Test
    void veryLargePaymentIsBlocked() {
        assertEquals(Decision.BLOCK, decisionFor(9000, 14, 0));
    }

    @Test
    void nightTimeBurstIsBlocked() {
        assertEquals(Decision.BLOCK, decisionFor(300, 3, 4));
    }

    @Test
    void decisionBandBoundaries() {
        assertEquals(Decision.APPROVE, Decision.fromScore(0.29));
        assertEquals(Decision.REVIEW, Decision.fromScore(0.30));
        assertEquals(Decision.REVIEW, Decision.fromScore(0.69));
        assertEquals(Decision.BLOCK, Decision.fromScore(0.70));
        assertEquals(Decision.BLOCK, Decision.fromScore(1.00));
    }

    @Test
    void explainsTheRiskSignals() {
        var result = model.score(new Features(300, 3, 4));
        assertTrue(result.reasons().stream().anyMatch(r -> r.contains("Unusual hour")));
        assertTrue(result.reasons().stream().anyMatch(r -> r.contains("last hour")));
    }
}
