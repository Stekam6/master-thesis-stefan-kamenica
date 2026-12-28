package evaluation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LatexTableTest {

    private final LatexTable latexTable = new LatexTable();

    @Test
    void detectorComparison_rendersAggregatedResultsForThreeDetectors() {
        // Aggregated TOTAL confusion-matrix counts (tp, fp, tn, fn, unknown, unknownPinned, groundTruthCount) per detector.
        EvaluationResult staticResult = new EvaluationResult("TOTAL", 303, 1, 138, 14, 19, 5, 456);
        EvaluationResult hybridResult = new EvaluationResult("TOTAL", 312, 10, 129, 5, 29, 27, 456);
        EvaluationResult lightResult = new EvaluationResult("TOTAL", 307, 45, 105, 10, 36, 29, 456);

        List<LatexTable.DetectorRow> rows = List.of(
                new LatexTable.DetectorRow("Static", staticResult),
                new LatexTable.DetectorRow("Hybrid", hybridResult),
                new LatexTable.DetectorRow("Lightweight", lightResult));

        String expected = String.join("\n",
                "\\begin{table}[htb]",
                "    \\centering",
                "    \\begin{tabularx}{\\textwidth}{|Y|c|c|c|c|c|c|c|c|c|c|}",
                "        \\hline",
                "        \\textbf{Detector} & \\textbf{TP} & \\textbf{TN} & \\textbf{FP} & \\textbf{FN} & \\textbf{AC} & \\textbf{SAC} & \\textbf{PR} & \\textbf{RE} & \\textbf{CO} & \\textbf{F\\textsubscript{1}} \\\\ \\hline",
                "        Static & 303 & 138 & 1 & 14 & 0.967 & 0.956 & 0.997 & 0.956 & 0.958 & 0.976 \\\\ \\hline",
                "        Hybrid & 312 & 129 & 10 & 5 & 0.967 & 0.908 & 0.969 & 0.984 & 0.936 & 0.977 \\\\ \\hline",
                "        Lightweight & 307 & 105 & 45 & 10 & 0.882 & 0.820 & 0.872 & 0.968 & 0.921 & 0.918 \\\\ \\hline",
                "    \\end{tabularx}",
                "    \\caption{Aggregated evaluation results per detector across the dataset.}",
                "    \\label{tab:detector_comparison_results}",
                "\\end{table}") + "\n";

        assertEquals(expected, latexTable.detectorComparison(rows));
    }

    @Test
    void detectorComparisonByProject_rendersAccCovF1PerDetectorForEachProject() {
        List<String> detectorLabels = List.of("Static", "Dynamic", "Light");

        LatexTable.ProjectRow cs1 = new LatexTable.ProjectRow("CS1", List.of(
                new EvaluationResult("CS1", 3, 1, 0, 0, 0, 0, 4),
                new EvaluationResult("CS1", 1, 0, 1, 0, 0, 0, 2),
                new EvaluationResult("CS1", 0, 0, 4, 0, 1, 1, 4)));
        LatexTable.ProjectRow cs2 = new LatexTable.ProjectRow("CS2", List.of(
                new EvaluationResult("CS2", 2, 0, 2, 0, 0, 0, 4),
                new EvaluationResult("CS2", 2, 2, 0, 0, 0, 0, 4),
                new EvaluationResult("CS2", 1, 1, 1, 1, 0, 0, 4)));

        String expected = String.join("\n",
                "\\begin{sidewaystable}",
                "    \\centering",
                "    \\begin{tabularx}{\\textwidth}{|Y|ccc|ccc|ccc|}",
                "        \\hline",
                "        & \\multicolumn{3}{c|}{\\textbf{Static}} & \\multicolumn{3}{c|}{\\textbf{Dynamic}} & \\multicolumn{3}{c|}{\\textbf{Light}} \\\\ \\hline",
                "        \\textbf{Project ID} & \\textbf{AC} & \\textbf{CO} & \\textbf{F\\textsubscript{1}} & \\textbf{AC} & \\textbf{CO} & \\textbf{F\\textsubscript{1}} & \\textbf{AC} & \\textbf{CO} & \\textbf{F\\textsubscript{1}} \\\\ \\hline",
                "        CS1 & 0.750 & 1.000 & 0.857 & 1.000 & 1.000 & 1.000 & 1.000 & 0.750 & N/A \\\\ \\hline",
                "        CS2 & 1.000 & 1.000 & 1.000 & 0.500 & 1.000 & 0.667 & 0.500 & 1.000 & 0.500 \\\\ \\hline",
                "        \\hline",
                // Median over the project rows per column; the N/A F1 of Light in CS1 is excluded.
                "        \\textbf{Median} & 0.875 & 1.000 & 0.929 & 0.750 & 1.000 & 0.833 & 0.750 & 0.875 & 0.500 \\\\ \\hline",
                "    \\end{tabularx}",
                "    \\caption{Per-project evaluation results for each detector.}",
                "    \\label{tab:detector_comparison_projects}",
                "\\end{sidewaystable}") + "\n";

        assertEquals(expected, latexTable.detectorComparisonByProject(detectorLabels, List.of(cs1, cs2),
                "Per-project evaluation results for each detector.", "tab:detector_comparison_projects"));
    }

    @Test
    void detectorRowsByProject_rendersCountsAndMetricsInOneRowPerDetector() {
        List<String> detectorLabels = List.of("Static", "Dynamic", "Light", "Vass");

        // EvaluationResult takes (tp, fp, tn, fn, unknown, unknownPinned, groundTruthCount); the table lists TP, FP, FN, TN.
        LatexTable.ProjectRow cs1 = new LatexTable.ProjectRow("CS1", List.of(
                new EvaluationResult("CS1", 2, 0, 2, 0, 0, 0, 4),
                new EvaluationResult("CS1", 2, 2, 0, 0, 0, 0, 4),
                new EvaluationResult("CS1", 1, 1, 1, 1, 0, 0, 4),
                new EvaluationResult("CS1", 3, 1, 0, 0, 0, 0, 4)));
        LatexTable.ProjectRow cs2 = new LatexTable.ProjectRow("CS2", List.of(
                new EvaluationResult("CS2", 0, 0, 4, 0, 1, 1, 4),
                new EvaluationResult("CS2", 1, 0, 1, 0, 0, 0, 2),
                new EvaluationResult("CS2", 2, 2, 0, 0, 0, 0, 4),
                new EvaluationResult("CS2", 5, 1, 3, 2, 0, 0, 11)));

        String expected = String.join("\n",
                "\\begin{table}[htb]",
                "    \\centering",
                "    \\begin{tabular}{|c|l|cccc|ccc|}",
                "        \\hline",
                "        \\textbf{Project ID} & \\textbf{Detector} & \\textbf{TP} & \\textbf{FP} & \\textbf{FN} & \\textbf{TN} & \\textbf{AC} & \\textbf{CO} & \\textbf{F\\textsubscript{1}} \\\\ \\hline",
                "        CS1 & Static & 2 & 0 & 0 & 2 & 1.000 & 1.000 & 1.000 \\\\",
                "         & Dynamic & 2 & 2 & 0 & 0 & 0.500 & 1.000 & 0.667 \\\\",
                "         & Light & 1 & 1 & 1 & 1 & 0.500 & 1.000 & 0.500 \\\\",
                "         & Vass & 3 & 1 & 0 & 0 & 0.750 & 1.000 & 0.857 \\\\ \\hline",
                "        CS2 & Static & 0 & 0 & 0 & 4 & 1.000 & 0.750 & N/A \\\\",
                "         & Dynamic & 1 & 0 & 0 & 1 & 1.000 & 1.000 & 1.000 \\\\",
                "         & Light & 2 & 2 & 0 & 0 & 0.500 & 1.000 & 0.667 \\\\",
                "         & Vass & 5 & 1 & 2 & 3 & 0.727 & 1.000 & 0.769 \\\\ \\hline",
                "    \\end{tabular}",
                "    \\caption{Baseline comparison caption.}",
                "    \\label{tab:baseline}",
                "\\end{table}") + "\n";

        assertEquals(expected, latexTable.detectorRowsByProject(detectorLabels, List.of(cs1, cs2),
                "Baseline comparison caption.", "tab:baseline"));
    }

    @Test
    void metric_formatsFractionWithThreeDecimals() {
        assertEquals("0.872", LatexTable.metric(307.0 / 352.0));
    }

    @Test
    void metric_rendersNaNAsNotApplicable() {
        assertEquals("N/A", LatexTable.metric(Double.NaN));
    }

    @Test
    void median_ofOddNumberOfValues_isTheMiddleValue() {
        assertEquals(0.875, LatexTable.median(List.of(1.0, 0.326, 0.875, 0.625, 0.979)));
    }

    @Test
    void median_ofEvenNumberOfValues_isTheMeanOfTheTwoMiddleValues() {
        assertEquals(0.75, LatexTable.median(List.of(1.0, 0.5, 0.7, 0.8)));
    }

    @Test
    void median_excludesUndefinedValues() {
        assertEquals(0.9, LatexTable.median(List.of(Double.NaN, 0.9, 1.0, Double.NaN, 0.8)));
    }

    @Test
    void median_withoutDefinedValues_isUndefined() {
        assertEquals(Double.NaN, LatexTable.median(List.of(Double.NaN, Double.NaN)));
    }
}
