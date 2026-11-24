package evaluation;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class EvaluationService {

    public EvaluationResult evaluate(String project,
                                     List<Entry> groundTruth,
                                     List<Entry> detectorResults) {
        Map<String, Classification> detectorByKey = new HashMap<>();
        for (Entry e : detectorResults) {
            detectorByKey.put(e.key(), e.classification());
        }

        int tp = 0, fp = 0, tn = 0, fn = 0, unknown = 0;
        Set<String> seenGtKeys = new HashSet<>();

        for (Entry gt : groundTruth) {
            String key = gt.key();
            seenGtKeys.add(key);
            Classification gtClass = gt.classification();
            Classification detClass = detectorByKey.get(key);

            if (detClass == null || detClass == Classification.UNKNOWN) {
                // The detector either did not report this GT dependency at all or classified it as UNKNOWN
                // Such cases are folded into the confusion matrix so that they influence precision/recall/F1/accuracy:
                // GT == FUZZY  --> FN (missed fuzzy dependency, hurts recall)
                // GT == PINNED --> TN (no fuzzy claim made, and none was expected)
                // The `unknown` counter is additionally incremented purely for diagnostic
                // purposes (coverage metric) and is a subset of fn + tn.
                unknown++;
                if (gtClass == Classification.FUZZY) {
                    fn++;
                } else { // PINNED
                    tn++;
                }
                continue;
            }

            if (gtClass == Classification.FUZZY && detClass == Classification.FUZZY) {
                tp++;
            } else if (gtClass == Classification.PINNED && detClass == Classification.PINNED) {
                tn++;
            } else if (gtClass == Classification.FUZZY && detClass == Classification.PINNED) {
                fn++;
            } else if (gtClass == Classification.PINNED && detClass == Classification.FUZZY) {
                fp++;
            } else {
                throw new IllegalStateException(
                        "Unexpected GT/Detector combination for " + key
                                + ": gt=" + gtClass + ", detector=" + detClass);
            }
        }

        // Detector entries that are not in the GT - fuzzy -> FP, pinned -> FN, unknown -> ignored
        for (Entry det : detectorResults) {
            if (seenGtKeys.contains(det.key())) {
                continue;
            }
            switch (det.classification()) {
                case FUZZY -> fp++;
                case PINNED -> fn++;
                case UNKNOWN -> { /* ignored */ }
            }
        }

        return new EvaluationResult(project, tp, fp, tn, fn, unknown, groundTruth.size());
    }


     //Sums up all per-project results into a single TOTAL result.
     //Metrics are recomputed from the summed counts
    public EvaluationResult aggregate(List<EvaluationResult> perProject) {
        int tp = 0, fp = 0, tn = 0, fn = 0, unknown = 0, groundTruthCount = 0;
        for (EvaluationResult r : perProject) {
            tp += r.tp();
            fp += r.fp();
            tn += r.tn();
            fn += r.fn();
            unknown += r.unknown();
            groundTruthCount += r.groundTruthCount();
        }
        return new EvaluationResult("TOTAL", tp, fp, tn, fn, unknown, groundTruthCount);
    }
}
