package evaluation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EvaluationServiceTest {

    private final EvaluationService service = new EvaluationService();

    private static Entry e(String mod, String file, String dep, Classification c) {
        return new Entry(mod, file, dep, c);
    }

    @Test
    void fuzzyGt_fuzzyDetector_isTp() {
        var r = service.evaluate("p",
                List.of(e("m", "pom.xml", "g:a", Classification.FUZZY)),
                List.of(e("m", "pom.xml", "g:a", Classification.FUZZY)));
        assertEquals(1, r.tp());
        assertEquals(0, r.fp() + r.tn() + r.fn() + r.unknown());
    }

    @Test
    void pinnedGt_pinnedDetector_isTn() {
        var r = service.evaluate("p",
                List.of(e("m", "pom.xml", "g:a", Classification.PINNED)),
                List.of(e("m", "pom.xml", "g:a", Classification.PINNED)));
        assertEquals(1, r.tn());
    }

    @Test
    void fuzzyGt_pinnedDetector_isFn() {
        var r = service.evaluate("p",
                List.of(e("m", "pom.xml", "g:a", Classification.FUZZY)),
                List.of(e("m", "pom.xml", "g:a", Classification.PINNED)));
        assertEquals(1, r.fn());
    }

    @Test
    void pinnedGt_fuzzyDetector_isFp() {
        var r = service.evaluate("p",
                List.of(e("m", "pom.xml", "g:a", Classification.PINNED)),
                List.of(e("m", "pom.xml", "g:a", Classification.FUZZY)));
        assertEquals(1, r.fp());
    }

    @Test
    void detectorUnknownOnKnownGt_foldedIntoFnTn_andTrackedInUnknownBucket() {
        var r = service.evaluate("p",
                List.of(
                        e("m", "pom.xml", "g:a", Classification.FUZZY),
                        e("m", "pom.xml", "g:b", Classification.PINNED)),
                List.of(
                        e("m", "pom.xml", "g:a", Classification.UNKNOWN),
                        e("m", "pom.xml", "g:b", Classification.UNKNOWN)));
        assertEquals(1, r.fn());
        assertEquals(1, r.tn());
        assertEquals(0, r.tp());
        assertEquals(0, r.fp());
        assertEquals(2, r.unknown());
    }

    @Test
    void gtMissingInDetector_foldedIntoFnTn_andTrackedInUnknownBucket() {
        var r = service.evaluate("p",
                List.of(
                        e("m", "pom.xml", "g:a", Classification.FUZZY),
                        e("m", "pom.xml", "g:b", Classification.PINNED)),
                List.of());
        assertEquals(1, r.fn());
        assertEquals(1, r.tn());
        assertEquals(0, r.tp());
        assertEquals(0, r.fp());
        assertEquals(2, r.unknown());
    }

    @Test
    void unresolvedPinnedGt_isTrackedInUnknownPinnedBucket() {
        // g:a pinned + UNKNOWN, g:b pinned + not reported -> both unresolved pinned
        // g:c fuzzy + UNKNOWN -> unresolved, but fuzzy
        // g:d pinned + PINNED -> definitive TN, not unresolved
        var r = service.evaluate("p",
                List.of(
                        e("m", "pom.xml", "g:a", Classification.PINNED),
                        e("m", "pom.xml", "g:b", Classification.PINNED),
                        e("m", "pom.xml", "g:c", Classification.FUZZY),
                        e("m", "pom.xml", "g:d", Classification.PINNED)),
                List.of(
                        e("m", "pom.xml", "g:a", Classification.UNKNOWN),
                        e("m", "pom.xml", "g:c", Classification.UNKNOWN),
                        e("m", "pom.xml", "g:d", Classification.PINNED)));
        assertEquals(3, r.tn());
        assertEquals(1, r.fn());
        assertEquals(3, r.unknown());
        assertEquals(2, r.unknownPinned());
    }

    @Test
    void detectorOnlyUnknown_isNotTrackedInUnknownPinnedBucket() {
        var r = service.evaluate("p",
                List.of(),
                List.of(e("m", "pom.xml", "g:x", Classification.UNKNOWN)));
        assertEquals(0, r.unknownPinned());
    }

    @Test
    void evaluateGroundTruthOnly_ignoresDetectorResultsWithoutGroundTruthCounterpart() {
        // GT: g:a fuzzy (detected FUZZY -> TP), g:b pinned (not reported -> TN, unresolved pinned)
        // detector-only results g:x (FUZZY) and g:y (PINNED) are excluded instead of counted as FP / FN
        var r = service.evaluateGroundTruthOnly("p",
                List.of(
                        e("m", "pom.xml", "g:a", Classification.FUZZY),
                        e("m", "pom.xml", "g:b", Classification.PINNED)),
                List.of(
                        e("m", "pom.xml", "g:a", Classification.FUZZY),
                        e("m", "pom.xml", "g:x", Classification.FUZZY),
                        e("m", "pom.xml", "g:y", Classification.PINNED)));
        assertEquals("p", r.project());
        assertEquals(1, r.tp());
        assertEquals(0, r.fp());
        assertEquals(1, r.tn());
        assertEquals(0, r.fn());
        assertEquals(1, r.unknown());
        assertEquals(1, r.unknownPinned());
        assertEquals(2, r.groundTruthCount());
    }

    @Test
    void detectorOnly_fuzzyIsFp_pinnedIsFn_unknownIgnored() {
        var r = service.evaluate("p",
                List.of(),
                List.of(
                        e("m", "pom.xml", "g:a", Classification.FUZZY),
                        e("m", "pom.xml", "g:b", Classification.PINNED),
                        e("m", "pom.xml", "g:c", Classification.UNKNOWN)));
        assertEquals(1, r.fp());
        assertEquals(1, r.fn());
        assertEquals(0, r.unknown());
    }

    @Test
    void metrics_numericCheck() {
        // TP=3, FP=1, FN=1 -> P=0.75, R=0.75, F1=0.75
        var r = new EvaluationResult("p", 3, 1, 0, 1, 0, 0, 5);
        assertEquals(0.75, r.precision(), 1e-9);
        assertEquals(0.75, r.recall(), 1e-9);
        assertEquals(0.75, r.f1(), 1e-9);
    }

    @Test
    void metrics_divisionByZero_returnsNaN_forUndefinedMetrics() {
        // No samples at all: precision/recall/f1/accuracy/strict accuracy/coverage are all undefined (N/A).
        var r = new EvaluationResult("p", 0, 0, 0, 0, 0, 0, 0);
        assertTrue(Double.isNaN(r.precision()));
        assertTrue(Double.isNaN(r.recall()));
        assertTrue(Double.isNaN(r.f1()));
        assertTrue(Double.isNaN(r.accuracy()));
        assertTrue(Double.isNaN(r.strictAccuracy()));
        assertTrue(Double.isNaN(r.coverage()));
    }

    @Test
    void allPinnedCorrect_accuracyIsOne_precisionRecallF1AreNaN() {
        var r = new EvaluationResult("p", 0, 0, 6, 0, 0, 0, 6);
        assertEquals(1.0, r.accuracy(), 1e-9);
        assertTrue(Double.isNaN(r.precision()));
        assertTrue(Double.isNaN(r.recall()));
        assertTrue(Double.isNaN(r.f1()));
    }

    @Test
    void allPinnedSomeMisclassifiedAsFuzzy_precisionIsZero_recallAndF1AreNaN() {
        var r = new EvaluationResult("p", 0, 2, 4, 0, 0, 0, 6);
        assertEquals(0.0, r.precision(), 1e-9);
        assertTrue(Double.isNaN(r.recall()));
        assertTrue(Double.isNaN(r.f1()));
        assertEquals(4.0 / 6.0, r.accuracy(), 1e-9);
    }

    @Test
    void accuracy_numericCheck() {
        var r = new EvaluationResult("p", 3, 1, 4, 2, 0, 0, 10);
        assertEquals(0.7, r.accuracy(), 1e-9);
    }

    @Test
    void strictAccuracy_countsUnresolvedPinnedAsError() {
        // TP=3, FP=1, TN=4 (2 of them unresolved pinned), FN=2 -> 10 entries
        // accuracy = (3 + 4) / 10 = 0.7; strict accuracy = (3 + 4 - 2) / 10 = 0.5
        var r = new EvaluationResult("p", 3, 1, 4, 2, 3, 2, 10);
        assertEquals(0.7, r.accuracy(), 1e-9);
        assertEquals(0.5, r.strictAccuracy(), 1e-9);
    }

    @Test
    void coverage_isDefinitiveFractionOfGroundTruth() {
        // groundTruthCount = 4; unknown = 1 (subset of fn+tn)
        // coverage = (groundTruthCount - unknown) / groundTruthCount = 3 / 4 = 0.75
        var r = new EvaluationResult("p", 2, 1, 1, 0, 1, 1, 4);
        assertEquals(0.75, r.coverage(), 1e-9);
    }

    @Test
    void coverage_excludesDetectorResultsWithoutGroundTruthCounterpart() {
        // GT: g:a (detected FUZZY -> TP), g:b (not reported -> TN, unknown)
        // detector-only results g:x and g:y (FUZZY) -> 2 FP, but they are not ground-truth entries
        // coverage = (groundTruth - unknown) / groundTruth = (2 - 1) / 2 = 0.5
        var r = service.evaluate("p",
                List.of(
                        e("m", "pom.xml", "g:a", Classification.FUZZY),
                        e("m", "pom.xml", "g:b", Classification.PINNED)),
                List.of(
                        e("m", "pom.xml", "g:a", Classification.FUZZY),
                        e("m", "pom.xml", "g:x", Classification.FUZZY),
                        e("m", "pom.xml", "g:y", Classification.FUZZY)));
        assertEquals(1, r.tp());
        assertEquals(2, r.fp());
        assertEquals(1, r.tn());
        assertEquals(1, r.unknown());
        assertEquals(0.5, r.coverage(), 1e-9);
    }

    @Test
    void aggregate_sumsCountsAcrossProjects() {
        var a = new EvaluationResult("a", 1, 2, 3, 4, 5, 3, 10);
        var b = new EvaluationResult("b", 10, 20, 30, 40, 50, 30, 100);
        var total = service.aggregate(List.of(a, b));
        assertEquals("TOTAL", total.project());
        assertEquals(11, total.tp());
        assertEquals(22, total.fp());
        assertEquals(33, total.tn());
        assertEquals(44, total.fn());
        assertEquals(55, total.unknown());
        assertEquals(33, total.unknownPinned());
        assertEquals(110, total.groundTruthCount());
    }
}
