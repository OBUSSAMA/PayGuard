package dev.payguard.fraud;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * The scoring model: a logistic regression whose weights come from fraud-model-v1.json
 * (trained offline with scripts/train_fraud_model.py on synthetic data).
 * It is loaded once at startup. Swapping it for an ONNX/PMML model only means changing this class.
 */
@Component
public class FraudModel {

    /** The signals the model sees. All non-personal. */
    public record Features(double amount, int hourOfDay, int velocity1h) {
        public String canonical() { return amount + "|" + hourOfDay + "|" + velocity1h; }
    }

    public record Result(double score, List<String> reasons) { }

    private final String version;
    private final String algorithm;
    private final String trainedAt;
    private final String trainingNote;
    private final double bias;
    private final Map<String, Double> weights = new LinkedHashMap<>();

    public FraudModel(ObjectMapper mapper) {
        try (InputStream in = getClass().getResourceAsStream("/fraud-model-v1.json")) {
            JsonNode n = mapper.readTree(in);
            this.version = n.get("version").asText();
            this.algorithm = n.get("algorithm").asText();
            this.trainedAt = n.get("trainedAt").asText();
            this.trainingNote = n.get("trainingNote").asText();
            this.bias = n.get("bias").asDouble();
            n.get("weights").fields().forEachRemaining(e -> weights.put(e.getKey(), e.getValue().asDouble()));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load the fraud model", e);
        }
    }

    public String version() { return version; }
    public String algorithm() { return algorithm; }
    public String trainedAt() { return trainedAt; }
    public String trainingNote() { return trainingNote; }
    public Map<String, Double> weights() { return weights; }

    public Result score(Features f) {
        double amountLog = Math.log(1 + f.amount());
        double highAmount = f.amount() >= 1000 ? 1 : 0;
        double night = f.hourOfDay() < 6 ? 1 : 0;
        double velocity = Math.min(f.velocity1h(), 10);

        double z = bias
                + weights.getOrDefault("amountLog", 0.0) * amountLog
                + weights.getOrDefault("highAmount", 0.0) * highAmount
                + weights.getOrDefault("night", 0.0) * night
                + weights.getOrDefault("velocity", 0.0) * velocity;
        double p = 1.0 / (1.0 + Math.exp(-z));
        double score = Math.round(p * 10_000d) / 10_000d;

        // Explainability: plain-language reasons for the strongest signals.
        List<String> reasons = new ArrayList<>();
        if (night == 1) reasons.add(String.format("Unusual hour: %02d:00 (UTC)", f.hourOfDay()));
        if (f.velocity1h() >= 2) reasons.add(f.velocity1h() + " other payments from the same customer in the last hour");
        if (highAmount == 1) reasons.add(String.format("High amount: %,.2f", f.amount()));
        else if (amountLog * weights.getOrDefault("amountLog", 0.0) > 2.9) reasons.add("Amount above the typical range");
        if (reasons.isEmpty()) reasons.add("No risk signals detected");
        return new Result(score, reasons);
    }
}
