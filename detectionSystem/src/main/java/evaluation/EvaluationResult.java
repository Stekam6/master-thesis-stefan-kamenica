package evaluation;


 // Aggregated confusion-matrix counts for a single project (or for the TOTAL aggregate)
 // together with the derived metrics precision, recall, F1, accuracy, strict accuracy and coverage.
public record EvaluationResult(String project,
                               int tp,
                               int fp,
                               int tn,
                               int fn,
                               int unknown,
                               int unknownPinned,
                               int groundTruthCount) {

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

    // Strict accuracy = accuracy in which every unresolved ground-truth dependency counts as an
    // error. Unresolved fuzzy dependencies are already false negatives, so only the unresolved
    // pinned dependencies are removed from the true negatives - the denominator stays the same.
    public double strictAccuracy() {
        int denom = tp + tn + fp + fn;
        return denom == 0 ? Double.NaN : (double) (tp + tn - unknownPinned) / denom;
    }

    // Coverage = fraction of ground-truth dependencies for which the detector produced a
    // definitive FUZZY/PINNED classification. Detector results without a ground-truth
    // counterpart are part of the confusion matrix but not of the ground truth, so the
    // denominator is the number of ground-truth dependencies rather than tp + fp + tn + fn.
    public double coverage() {
        if (groundTruthCount == 0) {
            return Double.NaN;
        }
        int classifiedGt = groundTruthCount - unknown;
        return (double) classifiedGt / groundTruthCount;
    }
}
