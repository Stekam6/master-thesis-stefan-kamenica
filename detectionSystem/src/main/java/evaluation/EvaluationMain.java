package evaluation;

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
            "static",  "detection-results.csv",
            "dynamic", "dynamic-detection-results.csv",
            "light",   "light-dynamic-detection-results.csv"
    );

    private static final Path DEFAULT_PROJECTS_ROOT = Paths.get("projectsToBeLoaded");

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

        Path detectorCsv = Paths.get(csvName);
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
        for (Map.Entry<String, List<Entry>> e : gtByProject.entrySet()) {
            String project = e.getKey();
            List<Entry> gt = e.getValue();
            List<Entry> det = detectorByProject.getOrDefault(project, List.of());
            perProject.add(service.evaluate(project, gt, det));
        }

        EvaluationResult total = service.aggregate(perProject);
        List<EvaluationResult> all = new ArrayList<>(perProject);
        all.add(total);

        printToConsole(detectorType, perProject, total);
        Path csvOut = Paths.get("evaluation-results-" + detectorType + ".csv");
        Path xlsxOut = Paths.get("evaluation-results-" + detectorType + ".xlsx");
        writeCsv(csvOut, all);
        writeXlsx(xlsxOut, detectorType, all);
        System.out.println("[evaluation] wrote " + csvOut + " and " + xlsxOut);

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
        System.out.printf(Locale.ROOT, "  Coverage:   %.3f%n", r.coverage());
        System.out.printf(Locale.ROOT, "  Precision:  %.3f%n", r.precision());
        System.out.printf(Locale.ROOT, "  Recall:     %.3f%n", r.recall());
        System.out.printf(Locale.ROOT, "  F1-score:   %.3f%n", r.f1());
        System.out.println();
    }

    private static void writeCsv(Path file, List<EvaluationResult> all) throws IOException {
        try (BufferedWriter w = Files.newBufferedWriter(file)) {
            w.write("project,TP,FP,TN,FN,UNKNOWN,precision,recall,f1,coverage");
            w.newLine();
            for (EvaluationResult r : all) {
                w.write(String.format(Locale.ROOT,
                        "%s,%d,%d,%d,%d,%d,%.4f,%.4f,%.4f,%.4f",
                        r.project(), r.tp(), r.fp(), r.tn(), r.fn(), r.unknown(),
                        r.precision(), r.recall(), r.f1(), r.coverage()));
                w.newLine();
            }
        }
    }

    private static void writeXlsx(Path file, String detectorType,
                                  List<EvaluationResult> all) throws IOException {
        try (Workbook wb = new XSSFWorkbook();
             FileOutputStream out = new FileOutputStream(file.toFile())) {
            Sheet sheet = wb.createSheet("evaluation-" + detectorType);
            String[] headers = {"project", "TP", "FP", "TN", "FN", "UNKNOWN",
                    "precision", "recall", "f1", "coverage"};
            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }
            int rowIdx = 1;
            for (EvaluationResult r : all) {
                Row row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(r.project());
                row.createCell(1).setCellValue(r.tp());
                row.createCell(2).setCellValue(r.fp());
                row.createCell(3).setCellValue(r.tn());
                row.createCell(4).setCellValue(r.fn());
                row.createCell(5).setCellValue(r.unknown());
                row.createCell(6).setCellValue(r.precision());
                row.createCell(7).setCellValue(r.recall());
                row.createCell(8).setCellValue(r.f1());
                row.createCell(9).setCellValue(r.coverage());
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
        return line.split(",", -1);
    }
}
