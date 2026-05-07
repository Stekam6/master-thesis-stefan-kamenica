package dynamicDetection;

import dynamicDetection.detection.BuildFileScanner;
import dynamicDetection.detection.DynamicDetectionResult;
import dynamicDetection.detection.DynamicDetector;
import dynamicDetection.detection.PluginFilter;
import dynamicDetection.detection.PythonNameNormalizer;
import dynamicDetection.reporting.DynamicCsvExporter;
import dynamicDetection.reporting.DynamicExcelExporter;
import dynamicDetection.sbom.SbomParser;
import dynamicDetection.sbom.SbomRunner;
import staticDetection.detection.PinnedDependencyPrefixes;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;
import staticDetection.parsing.*;

import java.io.FileWriter;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

public class Main {

    private static final String DEFAULT_PROJECT_PATH = ".";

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

            // Step 3: Load and parse declared dependencies (static parsing)
            // Using BuildFileScanner which excludes installed/generated directories
            // (e.g., node_modules, target) to ensure only declared build files are analyzed.
            BuildFileScanner scanner = new BuildFileScanner();
            List<Path> buildFiles = scanner.scan(projectPath);
            System.out.println("Found " + buildFiles.size() + " build files.");

            // Build tool plugins are excluded from the dynamic detection
            PluginFilter pluginFilter = new PluginFilter();
            pluginFilter.initialize(buildFiles);
            List<BuildFileParser> parsers = List.of(
                    new MavenPomParser(),
                    new RequirementsTxtParser(),
                    new BuildGradleParser(),
                    new PackageJsonParser(),
                    new CsprojParser()
            );

            Map<Dependency, Path> dependencyToFile = new LinkedHashMap<>();
            for (Path file : buildFiles) {
                for (BuildFileParser parser : parsers) {
                    if (parser.supports(file)) {
                        List<Dependency> parsed = parser.parse(file);
                        for (Dependency dep : parsed) {
                            if (!pluginFilter.isPlugin(dep)) {
                                dependencyToFile.put(dep, file);
                            }
                        }
                    }
                }
            }
            System.out.println("Parsed " + dependencyToFile.size() + " declared dependencies from build files.");

            // Step 4: Compare declared vs installed
            DynamicDetector detector = new DynamicDetector();
            List<DynamicDetectionResult> results = new ArrayList<>();

            for (Map.Entry<Dependency, Path> entry : dependencyToFile.entrySet()) {
                Dependency declared = entry.getKey();
                Path file = entry.getValue();
                VersionType versionType;
                String installedVersion;
                if (PinnedDependencyPrefixes.isPinnedByName(declared.getName())) {
                    // Spring-style dependencies are pinned-by-default
                    versionType = VersionType.PINNED;
                    String looked = detector.lookupInstalledVersion(declared, installedVersionsByName);
                    installedVersion = looked != null ? looked : "N/A";
                } else {
                    versionType = detector.detect(declared, installedVersionsByName);
                    installedVersion = detector.lookupInstalledVersion(declared, installedVersionsByName);
                }

                String sourceFile = file.getFileName().toString();
                Path relativePath = Path.of(projectPath).toAbsolutePath().relativize(file.toAbsolutePath());
                String sourceProject = relativePath.getNameCount() > 0
                        ? relativePath.getName(0).toString()
                        : Path.of(projectPath).toAbsolutePath().getFileName().toString();
                String projectFolder = relativePath.getNameCount() > 2
                        ? relativePath.getParent().getFileName().toString()
                        : sourceProject;

                results.add(new DynamicDetectionResult(
                        declared,
                        installedVersion != null ? installedVersion : "N/A",
                        versionType,
                        sourceFile,
                        sourceProject,
                        projectFolder
                ));
            }

            // Step 5: Save raw SBOM JSON output
            String sbomOutputPath = "sbom-output.json";
            try (FileWriter writer = new FileWriter(sbomOutputPath)) {
                writer.write(sbomJson);
            }
            System.out.println("SBOM output saved to: " + sbomOutputPath);

            // Step 6: Export results to Excel and CSV
            String excelOutputPath = "dynamic-detection-results.xlsx";
            new DynamicExcelExporter().export(results, excelOutputPath);
            System.out.println("Detection results exported to: " + excelOutputPath);

            String csvOutputPath = "dynamic-detection-results.csv";
            new DynamicCsvExporter().export(results, csvOutputPath);
            System.out.println("Detection results exported to: " + csvOutputPath);
            System.out.println("Total: " + results.size() + " dependencies analyzed.");

        } catch (Exception e) {
            System.err.println("Dynamic detection failed: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
