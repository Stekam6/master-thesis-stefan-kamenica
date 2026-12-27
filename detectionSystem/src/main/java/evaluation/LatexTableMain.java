package evaluation;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class LatexTableMain {

    // Detector type
    private static final List<String[]> DETECTORS = List.of(
            new String[]{"static", "Static"},
            new String[]{"full", "Hybrid"},
            new String[]{"light", "Lightweight"});

    // Project ID → project name
    private static final List<String[]> PROJECTS = List.of(
            new String[]{"CS1", "pdftk-master"},
            new String[]{"CS2", "fmd-server-master"},
            new String[]{"CS3", "isleward-master"},
            new String[]{"CS4", "phonetrack-android-master"},
            new String[]{"CS5", "eternaltwin-main"},
            new String[]{"CS6", "g-helper-main"},
            new String[]{"CS7", "UniTask-master"},
            new String[]{"CS8", "AutoMapper-main"},
            new String[]{"CS9", "gpt_academic-master"},
            new String[]{"CS10", "xxl-job-master"},
            new String[]{"CS11", "public-apis-master"});

    // Column-group label for the external baseline system in the baseline comparison table.
    private static final String BASELINE_LABEL = "Vassallo";

    private static final Path RESULTS_DIR =
            Paths.get(System.getenv().getOrDefault("RESULTS_DIR", "results"));

    private static final Path TABLES_DIR =
            Paths.get(System.getenv().getOrDefault(
                    "FORMATTED_TABLES_DIR",
                    RESULTS_DIR.resolveSibling("formatted table").toString()));

    // Optional baseline evaluation (same CSV schema as the detector results). When present, it
    // adds the baseline comparison table; when absent, that table is skipped.
    private static final Path BASELINE_METRICS =
            Paths.get(System.getenv().getOrDefault(
                    "BASELINE_METRICS",
                    TABLES_DIR.resolve("evaluation_metrics.csv").toString()));

    private LatexTableMain() {
        // utility class
    }

    public static void main(String[] args) throws IOException {
        LatexTable latexTable = new LatexTable();
        Files.createDirectories(TABLES_DIR);

        writeMetricsTable(latexTable);
        writeProjectsTable(latexTable);
        writeBaselineTable(latexTable);
    }

    private static void writeMetricsTable(LatexTable latexTable) throws IOException {
        List<LatexTable.DetectorRow> rows = new ArrayList<>();
        for (String[] detector : DETECTORS) {
            String type = detector[0];
            String label = detector[1];
            Path csv = RESULTS_DIR.resolve("evaluation-results-" + type + ".csv");
            rows.add(new LatexTable.DetectorRow(label, readAllRows(csv, true).get("TOTAL")));
        }
        writeTable(latexTable.detectorComparison(rows), "detector-comparison-metrics.tex");
    }

    private static void writeProjectsTable(LatexTable latexTable) throws IOException {
        Map<String, Map<String, EvaluationResult>> resultsByType = loadProjectDetectorResults();

        List<LatexTable.ProjectRow> rows = new ArrayList<>();
        for (String[] project : PROJECTS) {
            rows.add(new LatexTable.ProjectRow(project[0], projectResults(resultsByType, project[1])));
        }

        writeTable(latexTable.detectorComparisonByProject(projectDetectorLabels(), rows,
                        "Per-project evaluation results for each detector.",
                        "tab:detector_comparison_projects"),
                "detector-comparison-projects.tex");
    }

    private static void writeBaselineTable(LatexTable latexTable) throws IOException {
        if (!Files.isRegularFile(BASELINE_METRICS)) {
            System.out.println("[latex] baseline metrics not found (" + BASELINE_METRICS.toAbsolutePath()
                    + ") — skipping baseline comparison table.");
            return;
        }
        Map<String, EvaluationResult> baseline = readAllRows(BASELINE_METRICS, false);
        Map<String, Map<String, EvaluationResult>> resultsByType = loadProjectDetectorResults();

        List<String> detectorLabels = projectDetectorLabels();
        detectorLabels.add(BASELINE_LABEL);

        List<LatexTable.ProjectRow> rows = new ArrayList<>();
        for (String[] project : PROJECTS) {
            EvaluationResult baselineResult = baseline.get(project[1]);
            if (baselineResult == null) {
                continue; // the baseline system was not evaluated on this project
            }
            List<EvaluationResult> results = projectResults(resultsByType, project[1]);
            results.add(baselineResult);
            rows.add(new LatexTable.ProjectRow(project[0], results));
        }

        writeTable(latexTable.detectorRowsByProject(detectorLabels, rows,
                        "Per-project comparison of the detectors against the current state of the art.",
                        "tab:detector_comparison_baseline"),
                "detector-comparison-baseline-vassallo.tex");
    }

    static List<String> projectDetectorLabels() {
        List<String> labels = new ArrayList<>();
        for (String[] detector : DETECTORS) {
            labels.add(detector[1]);
        }
        return labels;
    }

    private static Map<String, Map<String, EvaluationResult>> loadProjectDetectorResults() throws IOException {
        Map<String, Map<String, EvaluationResult>> resultsByType = new LinkedHashMap<>();
        for (String[] detector : DETECTORS) {
            Path csv = RESULTS_DIR.resolve("evaluation-results-" + detector[0] + ".csv");
            resultsByType.put(detector[0], readAllRows(csv, true));
        }
        return resultsByType;
    }

    private static List<EvaluationResult> projectResults(
            Map<String, Map<String, EvaluationResult>> resultsByType, String projectName) {
        List<EvaluationResult> results = new ArrayList<>();
        for (String[] detector : DETECTORS) {
            EvaluationResult result = resultsByType.get(detector[0]).get(projectName);
            if (result == null) {
                throw new IllegalStateException("No row for project '" + projectName
                        + "' in " + detector[0] + " evaluation results.");
            }
            results.add(result);
        }
        return results;
    }

    private static void writeTable(String table, String fileName) throws IOException {
        Path out = TABLES_DIR.resolve(fileName);
        try (BufferedWriter w = Files.newBufferedWriter(out)) {
            w.write(table);
        }
        System.out.println("[latex] wrote " + out);
    }

    // Reads an evaluation-results CSV into a map from project name (including "TOTAL") to its
    // reconstructed confusion-matrix counts. Metrics are recomputed from these counts, identical
    // to the detector's own output. The baseline evaluation has no UNKNOWN_PINNED column, because
    // strict accuracy is reported for the detectors only; for its rows (withUnknownPinned = false)
    // unknownPinned is set to 0 and strict accuracy must not be read from them.
    private static Map<String, EvaluationResult> readAllRows(Path csv, boolean withUnknownPinned) throws IOException {
        if (!Files.isRegularFile(csv)) {
            throw new IllegalStateException("Evaluation results not found: " + csv.toAbsolutePath()
                    + " — run the detector (or its evaluation) first.");
        }
        List<String> lines = Files.readAllLines(csv);
        if (lines.isEmpty()) {
            throw new IllegalStateException("Evaluation results file is empty: " + csv.toAbsolutePath());
        }
        String[] header = lines.get(0).split(";", -1);
        int projectIdx = requireColumn(header, "project", csv);
        int tpIdx = requireColumn(header, "TP", csv);
        int fpIdx = requireColumn(header, "FP", csv);
        int tnIdx = requireColumn(header, "TN", csv);
        int fnIdx = requireColumn(header, "FN", csv);
        int unknownIdx = requireColumn(header, "UNKNOWN", csv);
        int unknownPinnedIdx = withUnknownPinned ? requireColumn(header, "UNKNOWN_PINNED", csv) : -1;
        int groundTruthIdx = requireColumn(header, "GROUND_TRUTH", csv);

        Map<String, EvaluationResult> rows = new LinkedHashMap<>();
        for (int i = 1; i < lines.size(); i++) {
            String raw = lines.get(i);
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String[] cols = raw.split(";", -1);
            String project = cols[projectIdx].trim();
            rows.put(project, new EvaluationResult(project,
                    Integer.parseInt(cols[tpIdx].trim()),
                    Integer.parseInt(cols[fpIdx].trim()),
                    Integer.parseInt(cols[tnIdx].trim()),
                    Integer.parseInt(cols[fnIdx].trim()),
                    Integer.parseInt(cols[unknownIdx].trim()),
                    withUnknownPinned ? Integer.parseInt(cols[unknownPinnedIdx].trim()) : 0,
                    Integer.parseInt(cols[groundTruthIdx].trim())));
        }
        return rows;
    }

    private static int requireColumn(String[] header, String name, Path csv) {
        for (int i = 0; i < header.length; i++) {
            if (header[i].trim().equalsIgnoreCase(name)) {
                return i;
            }
        }
        throw new IllegalArgumentException(
                "Missing required column '" + name + "' in evaluation CSV header: " + csv);
    }
}
