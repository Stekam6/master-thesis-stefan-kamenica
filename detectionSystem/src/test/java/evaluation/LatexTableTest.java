package evaluation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LatexTableTest {

    private final LatexTable latexTable = new LatexTable();

    @Test
    void detectorComparison_rendersAggregatedResultsForThreeDetectors() {
        // Aggregated TOTAL confusion-matrix counts (tp, fp, tn, fn, unknown) per detector.
        EvaluationResult staticResult = new EvaluationResult("TOTAL", 303, 1, 138, 14, 19);
        EvaluationResult hybridResult = new EvaluationResult("TOTAL", 312, 10, 129, 5, 29);
        EvaluationResult lightResult = new EvaluationResult("TOTAL", 307, 45, 105, 10, 36);

        List<LatexTable.DetectorRow> rows = List.of(
                new LatexTable.DetectorRow("Static", staticResult),
                new LatexTable.DetectorRow("Hybrid", hybridResult),
                new LatexTable.DetectorRow("Lightweight", lightResult));

        String expected = String.join("\n",
                "\\begin{table}[htb]",
                "    \\centering",
                "    \\begin{tabularx}{\\textwidth}{|Y|c|c|c|c|c|c|c|c|c|}",
                "        \\hline",
                "        \\textbf{Detector} & \\textbf{TP} & \\textbf{TN} & \\textbf{FP} & \\textbf{FN} & \\textbf{Acc} & \\textbf{Prec} & \\textbf{Rec} & \\textbf{Cov} & \\textbf{F1} \\\\ \\hline",
                "        Static & 303 & 138 & 1 & 14 & 96.71\\% & 99.67\\% & 95.58\\% & 95.83\\% & 97.58\\% \\\\ \\hline",
                "        Hybrid & 312 & 129 & 10 & 5 & 96.71\\% & 96.89\\% & 98.42\\% & 93.64\\% & 97.65\\% \\\\ \\hline",
                "        Lightweight & 307 & 105 & 45 & 10 & 88.22\\% & 87.22\\% & 96.85\\% & 92.29\\% & 91.78\\% \\\\ \\hline",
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
                new EvaluationResult("CS1", 3, 1, 0, 0, 0),
                new EvaluationResult("CS1", 1, 0, 1, 0, 0),
                new EvaluationResult("CS1", 0, 0, 4, 0, 1)));
        LatexTable.ProjectRow cs2 = new LatexTable.ProjectRow("CS2", List.of(
                new EvaluationResult("CS2", 2, 0, 2, 0, 0),
                new EvaluationResult("CS2", 2, 2, 0, 0, 0),
                new EvaluationResult("CS2", 1, 1, 1, 1, 0)));

        String expected = String.join("\n",
                "\\begin{sidewaystable}",
                "    \\centering",
                "    \\begin{tabularx}{\\textwidth}{|Y|ccc|ccc|ccc|}",
                "        \\hline",
                "        & \\multicolumn{3}{c|}{\\textbf{Static}} & \\multicolumn{3}{c|}{\\textbf{Dynamic}} & \\multicolumn{3}{c|}{\\textbf{Light}} \\\\ \\hline",
                "        \\textbf{Project ID} & \\textbf{Acc} & \\textbf{Cov} & \\textbf{F1} & \\textbf{Acc} & \\textbf{Cov} & \\textbf{F1} & \\textbf{Acc} & \\textbf{Cov} & \\textbf{F1} \\\\ \\hline",
                "        CS1 & 75.00\\% & 100.00\\% & 85.71\\% & 100.00\\% & 100.00\\% & 100.00\\% & 100.00\\% & 75.00\\% & N/A \\\\ \\hline",
                "        CS2 & 100.00\\% & 100.00\\% & 100.00\\% & 50.00\\% & 100.00\\% & 66.67\\% & 50.00\\% & 100.00\\% & 50.00\\% \\\\ \\hline",
                "    \\end{tabularx}",
                "    \\caption{Per-project evaluation results for each detector.}",
                "    \\label{tab:detector_comparison_projects}",
                "\\end{sidewaystable}") + "\n";

        assertEquals(expected, latexTable.detectorComparisonByProject(detectorLabels, List.of(cs1, cs2),
                "Per-project evaluation results for each detector.", "tab:detector_comparison_projects", false));
    }

    @Test
    void detectorComparisonByProject_appendsBaselineColumnGroup() {
        List<String> detectorLabels = List.of("Static", "Dynamic", "Light", "Vass");

        LatexTable.ProjectRow cs1 = new LatexTable.ProjectRow("CS1", List.of(
                new EvaluationResult("CS1", 2, 0, 2, 0, 0),
                new EvaluationResult("CS1", 2, 2, 0, 0, 0),
                new EvaluationResult("CS1", 1, 1, 1, 1, 0),
                new EvaluationResult("CS1", 3, 1, 0, 0, 0)));

        String expected = String.join("\n",
                "\\begin{sidewaystable}",
                "    \\centering",
                "    \\footnotesize",
                "    \\setlength{\\tabcolsep}{4pt}",
                "    \\begin{tabularx}{\\textwidth}{|Y|ccc|ccc|ccc|ccc|}",
                "        \\hline",
                "        & \\multicolumn{3}{c|}{\\textbf{Static}} & \\multicolumn{3}{c|}{\\textbf{Dynamic}} & \\multicolumn{3}{c|}{\\textbf{Light}} & \\multicolumn{3}{c|}{\\textbf{Vass}} \\\\ \\hline",
                "        \\textbf{Project ID} & \\textbf{Acc} & \\textbf{Cov} & \\textbf{F1} & \\textbf{Acc} & \\textbf{Cov} & \\textbf{F1} & \\textbf{Acc} & \\textbf{Cov} & \\textbf{F1} & \\textbf{Acc} & \\textbf{Cov} & \\textbf{F1} \\\\ \\hline",
                "        CS1 & 100.00\\% & 100.00\\% & 100.00\\% & 50.00\\% & 100.00\\% & 66.67\\% & 50.00\\% & 100.00\\% & 50.00\\% & 75.00\\% & 100.00\\% & 85.71\\% \\\\ \\hline",
                "    \\end{tabularx}",
                "    \\caption{Baseline comparison caption.}",
                "    \\label{tab:baseline}",
                "\\end{sidewaystable}") + "\n";

        assertEquals(expected, latexTable.detectorComparisonByProject(detectorLabels, List.of(cs1),
                "Baseline comparison caption.", "tab:baseline", true));
    }

    @Test
    void pct_formatsFractionAsTwoDecimalPercent() {
        assertEquals("87.22\\%", LatexTable.pct(307.0 / 352.0));
    }

    @Test
    void pct_rendersNaNAsNotApplicable() {
        assertEquals("N/A", LatexTable.pct(Double.NaN));
    }
}
