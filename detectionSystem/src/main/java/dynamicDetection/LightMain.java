package dynamicDetection;

import dynamicDetection.detection.DynamicDetectionResult;
import dynamicDetection.reporting.DynamicCsvExporter;
import dynamicDetection.reporting.DynamicExcelExporter;
import evaluation.EvaluationMain;

import java.nio.file.Path;
import java.util.List;



// Delegates the actual detection work to LightDynamicDetectionRunner and is
// only responsible for argument parsing and exporting the aggregated results.
public class LightMain {

    private static final String DEFAULT_PROJECTS_ROOT = "projectsToBeLoaded";

    public static void main(String[] args) {
        String rootArg = args.length > 0 ? args[0] : DEFAULT_PROJECTS_ROOT;
        Path rootPath = Path.of(rootArg);
        System.out.println("Scanning at: " + rootPath.toAbsolutePath());

        try {
            LightDynamicDetectionRunner runner = new LightDynamicDetectionRunner();
            List<DynamicDetectionResult> allResults = runner.runForAll(rootPath);

            // Final aggregated export across all projects
            String excelOutputPath = "light-dynamic-detection-results.xlsx";
            new DynamicExcelExporter().export(allResults, excelOutputPath);
            System.out.println("\nDetection results exported to: " + excelOutputPath);

            String csvOutputPath = "light-dynamic-detection-results.csv";
            new DynamicCsvExporter().export(allResults, csvOutputPath);
            System.out.println("Detection results exported to: " + csvOutputPath);

            // Run automatic evaluation against ground-truth files (if present)
            EvaluationMain.runFor("light");

        } catch (Exception e) {
            System.err.println("Light dynamic detection failed: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
