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
    void detectorUnknownOnKnownGt_goesToUnknownBucket() {
        var r = service.evaluate("p",
                List.of(
                        e("m", "pom.xml", "g:a", Classification.FUZZY),
                        e("m", "pom.xml", "g:b", Classification.PINNED)),
                List.of(
                        e("m", "pom.xml", "g:a", Classification.UNKNOWN),
                        e("m", "pom.xml", "g:b", Classification.UNKNOWN)));
        assertEquals(2, r.unknown());
        assertEquals(0, r.tp() + r.fp() + r.tn() + r.fn());
    }

    @Test
    void gtMissingInDetector_goesToUnknownBucket() {
        // A GT entry that is not present in the detector output at all is treated as
        // UNKNOWN (not classified) regardless of its GT classification — the detector
        // never even considered this dependency, so it must not be silently credited
        // as TN (or penalised as FN). This keeps coverage honest.
        var r = service.evaluate("p",
                List.of(
                        e("m", "pom.xml", "g:a", Classification.FUZZY),
                        e("m", "pom.xml", "g:b", Classification.PINNED)),
                List.of());
        assertEquals(0, r.fn());
        assertEquals(0, r.tn());
        assertEquals(2, r.unknown());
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
        var r = new EvaluationResult("p", 3, 1, 0, 1, 0);
        assertEquals(0.75, r.precision(), 1e-9);
        assertEquals(0.75, r.recall(), 1e-9);
        assertEquals(0.75, r.f1(), 1e-9);
    }

    @Test
    void metrics_divisionByZero_returnsNaN_forUndefinedMetrics() {
        // No samples at all: precision/recall/f1/accuracy are all undefined (N/A),
        // coverage stays 0.0 because there is nothing to cover.
        var r = new EvaluationResult("p", 0, 0, 0, 0, 0);
        assertTrue(Double.isNaN(r.precision()));
        assertTrue(Double.isNaN(r.recall()));
        assertTrue(Double.isNaN(r.f1()));
        assertTrue(Double.isNaN(r.accuracy()));
        assertEquals(0.0, r.coverage());
    }

    @Test
    void allPinnedCorrect_accuracyIsOne_precisionRecallF1AreNaN() {
        var r = new EvaluationResult("p", 0, 0, 6, 0, 0);
        assertEquals(1.0, r.accuracy(), 1e-9);
        assertTrue(Double.isNaN(r.precision()));
        assertTrue(Double.isNaN(r.recall()));
        assertTrue(Double.isNaN(r.f1()));
    }

    @Test
    void allPinnedSomeMisclassifiedAsFuzzy_precisionIsZero_recallAndF1AreNaN() {
        var r = new EvaluationResult("p", 0, 2, 4, 0, 0);
        assertEquals(0.0, r.precision(), 1e-9);
        assertTrue(Double.isNaN(r.recall()));
        assertTrue(Double.isNaN(r.f1()));
        assertEquals(4.0 / 6.0, r.accuracy(), 1e-9);
    }

    @Test
    void accuracy_numericCheck() {
        var r = new EvaluationResult("p", 3, 1, 4, 2, 0);
        assertEquals(0.7, r.accuracy(), 1e-9);
    }

    @Test
    void coverage_excludesUnknownFromNumerator() {
        var r = new EvaluationResult("p", 2, 1, 1, 0, 1);
        assertEquals(0.8, r.coverage(), 1e-9);
    }

    @Test
    void aggregate_sumsCountsAcrossProjects() {
        var a = new EvaluationResult("a", 1, 2, 3, 4, 5);
        var b = new EvaluationResult("b", 10, 20, 30, 40, 50);
        var total = service.aggregate(List.of(a, b));
        assertEquals("TOTAL", total.project());
        assertEquals(11, total.tp());
        assertEquals(22, total.fp());
        assertEquals(33, total.tn());
        assertEquals(44, total.fn());
        assertEquals(55, total.unknown());
    }
}
