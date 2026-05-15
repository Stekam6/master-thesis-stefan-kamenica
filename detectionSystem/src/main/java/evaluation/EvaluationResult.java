package evaluation;


 // Aggregated confusion-matrix counts for a single project (or for the TOTAL aggregate)
 // together with the derived metrics precision, recall, F1 and coverage.
 // UNKNOWN detector outputs are tracked in their own bucket and are intentionally not folded into FN/TN
public record EvaluationResult(String project,
                               int tp,
                               int fp,
                               int tn,
                               int fn,
                               int unknown) {

    public double precision() {
        int denom = tp + fp;
        return denom == 0 ? 0.0 : (double) tp / denom;
    }

    public double recall() {
        int denom = tp + fn;
        return denom == 0 ? 0.0 : (double) tp / denom;
    }

    public double f1() {
        double p = precision();
        double r = recall();
        return (p + r) == 0.0 ? 0.0 : 2 * p * r / (p + r);
    }

    public double coverage() {
        int classified = tp + fp + tn + fn;
        int total = classified + unknown;
        return total == 0 ? 0.0 : (double) classified / total;
    }
}
