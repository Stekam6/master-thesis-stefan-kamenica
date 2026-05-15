package evaluation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
    void gtMissingInDetector_fuzzyIsFn_pinnedIsTn() {
        var r = service.evaluate("p",
                List.of(
                        e("m", "pom.xml", "g:a", Classification.FUZZY),
                        e("m", "pom.xml", "g:b", Classification.PINNED)),
                List.of());
        assertEquals(1, r.fn());
        assertEquals(1, r.tn());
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
    void metrics_divisionByZero_returnsZero() {
        var r = new EvaluationResult("p", 0, 0, 0, 0, 0);
        assertEquals(0.0, r.precision());
        assertEquals(0.0, r.recall());
        assertEquals(0.0, r.f1());
        assertEquals(0.0, r.coverage());
    }

    @Test
    void coverage_excludesUnknownFromNumerator() {
        // 4 classified, 1 unknown -> coverage = 4/5 = 0.8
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
