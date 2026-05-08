package dynamicDetection;

import dynamicDetection.detection.BuildFileScanner;
import dynamicDetection.detection.DynamicDetectionResult;
import dynamicDetection.lightDetection.LightDynamicDetector;
import dynamicDetection.detection.PythonNameNormalizer;
import dynamicDetection.reporting.DynamicCsvExporter;
import dynamicDetection.reporting.DynamicExcelExporter;
import dynamicDetection.sbom.SbomParser;
import dynamicDetection.sbom.SbomRunner;
import staticDetection.model.Dependency;

import java.io.FileWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class LightMain {

    private static final String DEFAULT_PROJECT_PATH = "projectsToBeLoaded";

    public static void main(String[] args) {
        String projectPath = args.length > 0 ? args[0] : DEFAULT_PROJECT_PATH;
        System.out.println("Scanning project at: " + projectPath);

        try {
            // Step 1: Run SBOM tool
            SbomRunner sbomRunner = new SbomRunner();
            String sbomJson = sbomRunner.run(projectPath);
            System.out.println("SBOM scan completed. Output length: " + sbomJson.length() + " characters.");

            // Step 2: Parse SBOM output → installed dependencies
            SbomParser sbomParser = new SbomParser();
            List<Dependency> installedDependencies = sbomParser.parse(sbomJson);
            System.out.println("Parsed " + installedDependencies.size() + " installed dependencies from SBOM.");

            Map<String, String> installedVersionsByName = installedDependencies.stream()
                    .collect(Collectors.toMap(
                            PythonNameNormalizer::normalize,
                            Dependency::getVersion,
                            (existing, duplicate) -> existing));

            // Step 3: Discover build files (no structured parsing in light mode)
            BuildFileScanner scanner = new BuildFileScanner();
            List<Path> buildFiles = scanner.scan(projectPath);
            System.out.println("Found " + buildFiles.size() + " build files.");

            // Step 4: Heuristic line-by-line detection
            LightDynamicDetector detector = new LightDynamicDetector();
            List<DynamicDetectionResult> results = detector.detect(
                    buildFiles,
                    installedVersionsByName,
                    projectPath
            );

            // Step 5: Save raw SBOM JSON output
            String sbomOutputPath = "sbom-output.json";
            try (FileWriter writer = new FileWriter(sbomOutputPath)) {
                writer.write(sbomJson);
            }
            System.out.println("SBOM output saved to: " + sbomOutputPath);

            // Step 6: Export results to Excel and CSV (reusing the dynamic exporters)
            String excelOutputPath = "light-dynamic-detection-results.xlsx";
            new DynamicExcelExporter().export(results, excelOutputPath);
            System.out.println("Detection results exported to: " + excelOutputPath);

            String csvOutputPath = "light-dynamic-detection-results.csv";
            new DynamicCsvExporter().export(results, csvOutputPath);
            System.out.println("Detection results exported to: " + csvOutputPath);
            System.out.println("Total: " + results.size() + " dependencies analyzed.");

        } catch (Exception e) {
            System.err.println("Light dynamic detection failed: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
