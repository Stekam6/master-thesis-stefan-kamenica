package dynamicDetection;

import dynamicDetection.detection.DynamicDetectionResult;
import dynamicDetection.reporting.DynamicCsvExporter;
import dynamicDetection.reporting.DynamicExcelExporter;
import dynamicDetection.reporting.DynamicResultAdapter;
import evaluation.EvaluationMain;
import staticDetection.reporting.ProjectSummaryPrinter;

import java.nio.file.Path;
import java.util.List;


 //Delegates the actual detection work to DynamicDetectionRunner and
 //only responsible for argument parsing and exporting the aggregated results.
public class Main {

    private static final String DEFAULT_PROJECTS_ROOT =
            System.getenv().getOrDefault("DATASET_DIR", "dataset");

    public static void main(String[] args) {
        String rootArg = DynamicCliArgs.resolveRootArg(args, DEFAULT_PROJECTS_ROOT);
        boolean verbose = DynamicCliArgs.resolveVerbose(args);
        Path rootPath = Path.of(rootArg);
        System.out.println("Scanning at: " + rootPath.toAbsolutePath());

        // Output location: ENV RESULTS_DIR overrides default "." (current working dir).
        Path resultsDir = Path.of(System.getenv().getOrDefault("RESULTS_DIR", "results"));

        try {
            DynamicDetectionRunner runner = new DynamicDetectionRunner();
            List<DynamicDetectionResult> allResults = runner.runForAll(rootPath);

            java.nio.file.Files.createDirectories(resultsDir);

            // Final aggregated export across all projects
            String excelOutputPath = resultsDir.resolve("dynamic-detection-results.xlsx").toString();
            new DynamicExcelExporter().export(allResults, excelOutputPath);
            System.out.println("\nDetection results exported to: " + excelOutputPath);

            String csvOutputPath = resultsDir.resolve("dynamic-detection-results.csv").toString();
            new DynamicCsvExporter().export(allResults, csvOutputPath);
            System.out.println("Detection results exported to: " + csvOutputPath);

            // Per-project console summary (with optional --verbose details).
            // Reuses the static ProjectSummaryPrinter via DynamicResultAdapter.
            new ProjectSummaryPrinter().print(DynamicResultAdapter.adaptAll(allResults), verbose);

            // Run automatic evaluation against ground-truth files (if present)
            EvaluationMain.runFor("full");

        } catch (Exception e) {
            System.err.println("Dynamic detection failed: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
