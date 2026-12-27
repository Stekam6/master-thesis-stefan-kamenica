package evaluation;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class EvaluationMain {

    // Detector type → produced result CSV in the project root
    private static final Map<String, String> DETECTOR_CSV = Map.of(
            "static",  "static-detection-results.csv",
            "full", "dynamic-detection-results.csv",
            "light",   "light-dynamic-detection-results.csv"
    );

    private static final Path DEFAULT_PROJECTS_ROOT =
            Paths.get(System.getenv().getOrDefault("DATASET_DIR", "dataset"));

    private static final Path RESULTS_DIR =
            Paths.get(System.getenv().getOrDefault("RESULTS_DIR", "results"));

    private EvaluationMain() {
        // utility class
    }

    public static void main(String[] args) throws IOException {
        String detectorType = (args.length > 0) ? args[0].toLowerCase() : "static";
        runFor(detectorType);
    }


     //Runs the evaluation for one detector type. Called by the detector {@code Main}
     //classes at the end of their own run, and by {@link #main(String[])}.
    public static List<EvaluationResult> runFor(String detectorType) throws IOException {
        String csvName = DETECTOR_CSV.get(detectorType);
        if (csvName == null) {
            throw new IllegalArgumentException(
                    "Unknown detector type: '" + detectorType
                            + "'. Expected one of: " + DETECTOR_CSV.keySet());
        }

        Path detectorCsv = RESULTS_DIR.resolve(csvName);
        if (!Files.isRegularFile(detectorCsv)) {
            System.err.println("[evaluation] detector CSV not found: " + detectorCsv.toAbsolutePath()
                    + " — skipping evaluation for '" + detectorType + "'.");
            return List.of();
        }

        GroundTruthLoader gtLoader = new GroundTruthLoader();
        Map<String, List<Entry>> gtByProject = gtLoader.loadAll(DEFAULT_PROJECTS_ROOT);

        Map<String, List<Entry>> detectorByProject = loadDetectorResults(detectorCsv);

        EvaluationService service = new EvaluationService();
        List<EvaluationResult> perProject = new ArrayList<>();
        List<EvaluationResult> perProjectGroundTruthOnly = new ArrayList<>();
        for (Map.Entry<String, List<Entry>> e : gtByProject.entrySet()) {
            String project = e.getKey();
            List<Entry> gt = e.getValue();
            List<Entry> det = detectorByProject.getOrDefault(project, List.of());
            perProject.add(service.evaluate(project, gt, det));
            perProjectGroundTruthOnly.add(service.evaluateGroundTruthOnly(project, gt, det));
        }

        EvaluationResult total = service.aggregate(perProject);
        List<EvaluationResult> all = new ArrayList<>(perProject);
        all.add(total);

        printToConsole(detectorType, perProject, total);
        Files.createDirectories(RESULTS_DIR);
        Path csvOut = RESULTS_DIR.resolve("evaluation-results-" + detectorType + ".csv");
        Path xlsxOut = RESULTS_DIR.resolve("evaluation-results-" + detectorType + ".xlsx");
        writeCsv(csvOut, all);
        writeXlsx(xlsxOut, detectorType, all);
        System.out.println("[evaluation] wrote " + csvOut + " and " + xlsxOut);

        // Same evaluation restricted to the ground-truth dependencies (detector results without a
        // ground-truth counterpart left out), written separately for traceability.
        List<EvaluationResult> allGroundTruthOnly = new ArrayList<>(perProjectGroundTruthOnly);
        allGroundTruthOnly.add(service.aggregate(perProjectGroundTruthOnly));
        Path groundTruthOnlyCsvOut = RESULTS_DIR.resolve(
                "evaluation-results-" + detectorType + "-ground-truth-only.csv");
        writeCsv(groundTruthOnlyCsvOut, allGroundTruthOnly);
        System.out.println("[evaluation] wrote " + groundTruthOnlyCsvOut);

        return all;
    }

    private static void printToConsole(String detectorType,
                                       List<EvaluationResult> perProject,
                                       EvaluationResult total) {
        System.out.println();
        System.out.println("=== Evaluation: " + detectorType + " detector ===");
        System.out.println();
        for (EvaluationResult r : perProject) {
            printResultBlock(r);
        }
        System.out.println("=== TOTAL (" + detectorType + ") ===");
        printResultBlock(total);
    }

    private static void printResultBlock(EvaluationResult r) {
        int classified = r.tp() + r.fp() + r.tn() + r.fn();
        System.out.println("Project: " + r.project());
        System.out.printf(Locale.ROOT,
                "  Classified: %d (TP=%d, FP=%d, TN=%d, FN=%d)%n",
                classified, r.tp(), r.fp(), r.tn(), r.fn());
        System.out.printf(Locale.ROOT, "  Unknown:    %d%n", r.unknown());
        System.out.printf(Locale.ROOT, "  Unknown pinned: %d%n", r.unknownPinned());
        System.out.printf(Locale.ROOT, "  Ground truth: %d%n", r.groundTruthCount());
        System.out.printf(Locale.ROOT, "  Coverage:   %s%n", fmtMetric(r.coverage()));
        System.out.printf(Locale.ROOT, "  Accuracy:   %s%n", fmtMetric(r.accuracy()));
        System.out.printf(Locale.ROOT, "  Strict accuracy: %s%n", fmtMetric(r.strictAccuracy()));
        System.out.printf(Locale.ROOT, "  Precision:  %s%n", fmtMetric(r.precision()));
        System.out.printf(Locale.ROOT, "  Recall:     %s%n", fmtMetric(r.recall()));
        System.out.printf(Locale.ROOT, "  F1-score:   %s%n", fmtMetric(r.f1()));
        System.out.println();
    }

    // Formats a metric value for textual output: returns "N/A" for NaN (undefined metric),
    // otherwise a fixed-precision decimal representation.
    private static String fmtMetric(double value) {
        return Double.isNaN(value) ? "N/A" : String.format(Locale.ROOT, "%.3f", value);
    }

    private static String fmtMetricCsv(double value) {
        return Double.isNaN(value) ? "N/A" : String.format(Locale.ROOT, "%.4f", value);
    }

    // Writes a metric value into an XLSX cell. NaN (undefined metric) is written as the
    // string "N/A" so spreadsheets clearly distinguish "not applicable" from a numeric 0.
    private static void writeMetricCell(Cell cell, double value) {
        if (Double.isNaN(value)) {
            cell.setCellValue("N/A");
        } else {
            cell.setCellValue(value);
        }
    }

    private static void writeCsv(Path file, List<EvaluationResult> all) throws IOException {
        try (BufferedWriter w = Files.newBufferedWriter(file)) {
            w.write("project;TP;FP;TN;FN;UNKNOWN;UNKNOWN_PINNED;GROUND_TRUTH;precision;recall;f1;accuracy;strict_accuracy;coverage");
            w.newLine();
            for (EvaluationResult results : all) {
                w.write(String.format(Locale.ROOT,
                        "%s;%d;%d;%d;%d;%d;%d;%d;%s;%s;%s;%s;%s;%s",
                        results.project(), results.tp(), results.fp(), results.tn(), results.fn(), results.unknown(),
                        results.unknownPinned(), results.groundTruthCount(),
                        fmtMetricCsv(results.precision()), fmtMetricCsv(results.recall()),
                        fmtMetricCsv(results.f1()), fmtMetricCsv(results.accuracy()),
                        fmtMetricCsv(results.strictAccuracy()), fmtMetricCsv(results.coverage())));
                w.newLine();
            }
        }
    }

    private static void writeXlsx(Path file, String detectorType,
                                  List<EvaluationResult> all) throws IOException {
        try (Workbook wb = new XSSFWorkbook();
             FileOutputStream out = new FileOutputStream(file.toFile())) {
            Sheet sheet = wb.createSheet("evaluation-" + detectorType);
            String[] headers = {"project", "TP", "FP", "TN", "FN", "UNKNOWN", "UNKNOWN_PINNED", "GROUND_TRUTH",
                    "precision", "recall", "f1", "accuracy", "strict_accuracy", "coverage"};
            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }
            int rowIdx = 1;
            for (EvaluationResult result : all) {
                Row row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(result.project());
                row.createCell(1).setCellValue(result.tp());
                row.createCell(2).setCellValue(result.fp());
                row.createCell(3).setCellValue(result.tn());
                row.createCell(4).setCellValue(result.fn());
                row.createCell(5).setCellValue(result.unknown());
                row.createCell(6).setCellValue(result.unknownPinned());
                row.createCell(7).setCellValue(result.groundTruthCount());
                writeMetricCell(row.createCell(8), result.precision());
                writeMetricCell(row.createCell(9), result.recall());
                writeMetricCell(row.createCell(10), result.f1());
                writeMetricCell(row.createCell(11), result.accuracy());
                writeMetricCell(row.createCell(12), result.strictAccuracy());
                writeMetricCell(row.createCell(13), result.coverage());
            }
            for (int i = 0; i < headers.length; i++) {
                sheet.autoSizeColumn(i);
            }
            wb.write(out);
        }
    }


     //Parses a detector-results CSV (comma-separated, header in the first line) and
     //groups its rows by Source Project}.
    private static Map<String, List<Entry>> loadDetectorResults(Path csv) throws IOException {
        List<String> lines = Files.readAllLines(csv);
        Map<String, List<Entry>> result = new LinkedHashMap<>();
        if (lines.isEmpty()) {
            return result;
        }

        String[] header = splitCsv(lines.get(0));
        int srcProjectIdx     = requireColumn(header, "Source Project", csv);
        int projectFolderIdx  = requireColumn(header, "Project Folder", csv);
        int sourceFileIdx     = requireColumn(header, "Source File", csv);
        int nameIdx           = requireColumn(header, "Name", csv);
        int classificationIdx = requireColumn(header, "Classification", csv);

        for (int i = 1; i < lines.size(); i++) {
            String raw = lines.get(i);
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String[] cols = splitCsv(raw);
            int needed = Math.max(classificationIdx,
                    Math.max(nameIdx, Math.max(sourceFileIdx,
                            Math.max(projectFolderIdx, srcProjectIdx)))) + 1;
            if (cols.length < needed) {
                throw new IllegalArgumentException(
                        "Malformed detector row in " + csv + " (line " + (i + 1) + "): " + raw);
            }
            String sourceProject  = cols[srcProjectIdx].trim();
            String projectFolder  = cols[projectFolderIdx].trim();
            String sourceFile     = cols[sourceFileIdx].trim();
            String dependency     = cols[nameIdx].trim();
            Classification classification  = Classification.fromString(cols[classificationIdx].trim());

            Entry entry = new Entry(projectFolder, sourceFile, dependency, classification);
            result.computeIfAbsent(sourceProject, k -> new ArrayList<>()).add(entry);
        }
        return result;
    }

    private static int requireColumn(String[] header, String name, Path csv) {
        for (int i = 0; i < header.length; i++) {
            if (header[i].trim().equalsIgnoreCase(name)) {
                return i;
            }
        }
        throw new IllegalArgumentException(
                "Missing required column '" + name + "' in detector CSV header: " + csv);
    }

    private static String[] splitCsv(String line) {
        return line.split(";", -1);
    }
}
