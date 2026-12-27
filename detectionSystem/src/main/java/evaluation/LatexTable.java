package evaluation;

import java.util.List;
import java.util.Locale;

public final class LatexTable {

    // A labelled detector together with its aggregated evaluation result, one row of the
    // detector comparison table.
    public record DetectorRow(String label, EvaluationResult result) {
    }

    // Renders the detector comparison table: one row per detector with the aggregated
    // confusion-matrix counts and derived metrics across the whole dataset.
    public String detectorComparison(List<DetectorRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("\\begin{table}[htb]\n");
        sb.append("    \\centering\n");
        sb.append("    \\begin{tabularx}{\\textwidth}{|Y|c|c|c|c|c|c|c|c|c|c|}\n");
        sb.append("        \\hline\n");
        sb.append("        \\textbf{Detector} & \\textbf{TP} & \\textbf{TN} & \\textbf{FP} & \\textbf{FN}"
                + " & \\textbf{AC} & \\textbf{SAC} & \\textbf{PR} & \\textbf{RE} & \\textbf{CO} & \\textbf{F\\textsubscript{1}} \\\\ \\hline\n");
        for (DetectorRow row : rows) {
            EvaluationResult r = row.result();
            sb.append("        ")
                    .append(row.label()).append(" & ")
                    .append(r.tp()).append(" & ")
                    .append(r.tn()).append(" & ")
                    .append(r.fp()).append(" & ")
                    .append(r.fn()).append(" & ")
                    .append(metric(r.accuracy())).append(" & ")
                    .append(metric(r.strictAccuracy())).append(" & ")
                    .append(metric(r.precision())).append(" & ")
                    .append(metric(r.recall())).append(" & ")
                    .append(metric(r.coverage())).append(" & ")
                    .append(metric(r.f1()))
                    .append(" \\\\ \\hline\n");
        }
        sb.append("    \\end{tabularx}\n");
        sb.append("    \\caption{Aggregated evaluation results per detector across the dataset.}\n");
        sb.append("    \\label{tab:detector_comparison_results}\n");
        sb.append("\\end{table}\n");
        return sb.toString();
    }

    // A labelled project (table row) with its evaluation result under each detector, in the
    // same order as the detector labels passed to detectorComparisonByProject.
    public record ProjectRow(String label, List<EvaluationResult> results) {
    }

    // Renders the per-project comparison table: one row per project, with accuracy, coverage

    public String detectorComparisonByProject(List<String> detectorLabels, List<ProjectRow> rows,
                                              String caption, String label) {
        StringBuilder sb = new StringBuilder();
        sb.append("\\begin{sidewaystable}\n");
        sb.append("    \\centering\n");
        sb.append("    \\begin{tabularx}{\\textwidth}{|Y|");
        sb.append("ccc|".repeat(detectorLabels.size()));
        sb.append("}\n");
        sb.append("        \\hline\n");

        sb.append("        ");
        for (String detectorLabel : detectorLabels) {
            sb.append("& \\multicolumn{3}{c|}{\\textbf{").append(detectorLabel).append("}} ");
        }
        sb.append("\\\\ \\hline\n");

        sb.append("        \\textbf{Project ID}");
        for (int i = 0; i < detectorLabels.size(); i++) {
            sb.append(" & \\textbf{AC} & \\textbf{CO} & \\textbf{F\\textsubscript{1}}");
        }
        sb.append(" \\\\ \\hline\n");

        for (ProjectRow row : rows) {
            sb.append("        ").append(row.label());
            for (EvaluationResult r : row.results()) {
                sb.append(" & ").append(metric(r.accuracy()))
                        .append(" & ").append(metric(r.coverage()))
                        .append(" & ").append(metric(r.f1()));
            }
            sb.append(" \\\\ \\hline\n");
        }

        sb.append("    \\end{tabularx}\n");
        sb.append("    \\caption{").append(caption).append("}\n");
        sb.append("    \\label{").append(label).append("}\n");
        sb.append("\\end{sidewaystable}\n");
        return sb.toString();
    }


    public String detectorRowsByProject(List<String> detectorLabels, List<ProjectRow> rows,
                                        String caption, String label) {
        StringBuilder sb = new StringBuilder();
        sb.append("\\begin{table}[htb]\n");
        sb.append("    \\centering\n");
        sb.append("    \\begin{tabular}{|c|l|cccc|ccc|}\n");
        sb.append("        \\hline\n");
        sb.append("        \\textbf{Project ID} & \\textbf{Detector} & \\textbf{TP} & \\textbf{FP}"
                + " & \\textbf{FN} & \\textbf{TN} & \\textbf{AC} & \\textbf{CO} & \\textbf{F\\textsubscript{1}} \\\\ \\hline\n");

        for (ProjectRow row : rows) {
            for (int i = 0; i < detectorLabels.size(); i++) {
                EvaluationResult r = row.results().get(i);
                boolean lastOfProject = i == detectorLabels.size() - 1;
                sb.append("        ")
                        .append(i == 0 ? row.label() : "").append(" & ")
                        .append(detectorLabels.get(i)).append(" & ")
                        .append(r.tp()).append(" & ")
                        .append(r.fp()).append(" & ")
                        .append(r.fn()).append(" & ")
                        .append(r.tn()).append(" & ")
                        .append(metric(r.accuracy())).append(" & ")
                        .append(metric(r.coverage())).append(" & ")
                        .append(metric(r.f1()))
                        .append(lastOfProject ? " \\\\ \\hline\n" : " \\\\\n");
            }
        }

        sb.append("    \\end{tabular}\n");
        sb.append("    \\caption{").append(caption).append("}\n");
        sb.append("    \\label{").append(label).append("}\n");
        sb.append("\\end{table}\n");
        return sb.toString();
    }

    // Formats a metric fraction in the range 0-1 with three decimals (e.g. 0.9671 -> "0.967").
    // An undefined metric (NaN) is rendered as "N/A".
    static String metric(double value) {
        return Double.isNaN(value)
                ? "N/A"
                : String.format(Locale.ROOT, "%.3f", value);
    }
}
