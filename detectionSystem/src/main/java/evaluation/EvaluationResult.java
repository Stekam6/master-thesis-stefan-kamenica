package evaluation;


 // Aggregated confusion-matrix counts for a single project (or for the TOTAL aggregate)
 // together with the derived metrics precision, recall, F1, accuracy and coverage.
 // UNKNOWN detector outputs are tracked in their own bucket and are intentionally not folded into FN/TN.
public record EvaluationResult(String project,
                               int tp,
                               int fp,
                               int tn,
                               int fn,
                               int unknown) {

    public double precision() {
        int denom = tp + fp;
        return denom == 0 ? Double.NaN : (double) tp / denom;
    }

    public double recall() {
        int denom = tp + fn;
        return denom == 0 ? Double.NaN : (double) tp / denom;
    }

    public double f1() {
        double p = precision();
        double r = recall();
        if (Double.isNaN(p) || Double.isNaN(r)) {
            return Double.NaN;
        }
        return (p + r) == 0.0 ? Double.NaN : 2 * p * r / (p + r);
    }

    public double accuracy() {
        int denom = tp + tn + fp + fn;
        return denom == 0 ? Double.NaN : (double) (tp + tn) / denom;
    }

    public double coverage() {
        int classified = tp + fp + tn + fn;
        int total = classified + unknown;
        return total == 0 ? 0.0 : (double) classified / total;
    }
}
