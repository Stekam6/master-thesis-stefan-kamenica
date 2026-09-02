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

    // Detector type
    private static final List<String[]> PROJECT_DETECTORS = List.of(
            new String[]{"static", "Static"},
            new String[]{"full", "Dynamic"},
            new String[]{"light", "Light"});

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

    private static final Path RESULTS_DIR =
            Paths.get(System.getenv().getOrDefault("RESULTS_DIR", "results"));

    private static final Path TABLES_DIR =
            Paths.get(System.getenv().getOrDefault(
                    "FORMATTED_TABLES_DIR",
                    RESULTS_DIR.resolveSibling("formatted table").toString()));

    private LatexTableMain() {
        // utility class
    }

    public static void main(String[] args) throws IOException {
        LatexTable latexTable = new LatexTable();
        Files.createDirectories(TABLES_DIR);

        writeMetricsTable(latexTable);
        writeProjectsTable(latexTable);
    }

    private static void writeMetricsTable(LatexTable latexTable) throws IOException {
        List<LatexTable.DetectorRow> rows = new ArrayList<>();
        for (String[] detector : DETECTORS) {
            String type = detector[0];
            String label = detector[1];
            Path csv = RESULTS_DIR.resolve("evaluation-results-" + type + ".csv");
            rows.add(new LatexTable.DetectorRow(label, readAllRows(csv).get("TOTAL")));
        }
        writeTable(latexTable.detectorComparison(rows), "detector-comparison-metrics.tex");
    }

    private static void writeProjectsTable(LatexTable latexTable) throws IOException {
        Map<String, Map<String, EvaluationResult>> resultsByType = new LinkedHashMap<>();
        List<String> detectorLabels = new ArrayList<>();
        for (String[] detector : PROJECT_DETECTORS) {
            String type = detector[0];
            detectorLabels.add(detector[1]);
            Path csv = RESULTS_DIR.resolve("evaluation-results-" + type + ".csv");
            resultsByType.put(type, readAllRows(csv));
        }

        List<LatexTable.ProjectRow> rows = new ArrayList<>();
        for (String[] project : PROJECTS) {
            String projectId = project[0];
            String projectName = project[1];
            List<EvaluationResult> results = new ArrayList<>();
            for (String[] detector : PROJECT_DETECTORS) {
                EvaluationResult result = resultsByType.get(detector[0]).get(projectName);
                if (result == null) {
                    throw new IllegalStateException("No row for project '" + projectName
                            + "' in " + detector[0] + " evaluation results.");
                }
                results.add(result);
            }
            rows.add(new LatexTable.ProjectRow(projectId, results));
        }

        writeTable(latexTable.detectorComparisonByProject(detectorLabels, rows),
                "detector-comparison-projects.tex");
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
    // to the detector's own output.
    private static Map<String, EvaluationResult> readAllRows(Path csv) throws IOException {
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
                    Integer.parseInt(cols[unknownIdx].trim())));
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
