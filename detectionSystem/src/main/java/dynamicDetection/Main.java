package dynamicDetection;

import dynamicDetection.detection.DynamicDetectionResult;
import dynamicDetection.detection.DynamicDetector;
import dynamicDetection.sbom.SbomParser;
import dynamicDetection.sbom.SbomRunner;
import staticDetection.detection.DependencyIgnoreList;
import staticDetection.loading.FileLoader;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;
import staticDetection.parsing.*;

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
                    .collect(Collectors.toMap(Dependency::getName, Dependency::getVersion, (v1, v2) -> v1));

            // Step 3: Load and parse declared dependencies (static parsing)
            List<Path> buildFiles = FileLoader.loadFiles(projectPath);
            System.out.println("Found " + buildFiles.size() + " build files.");

            List<BuildFileParser> parsers = List.of(
                    new MavenPomParser(),
                    new RequirementsTxtParser(),
                    new BuildGradleParser(),
                    new PackageJsonParser(),
                    new CsprojParser()
            );

            List<Dependency> declaredDependencies = new ArrayList<>();
            for (Path file : buildFiles) {
                for (BuildFileParser parser : parsers) {
                    if (parser.supports(file)) {
                        List<Dependency> parsed = parser.parse(file);
                        for (Dependency dep : parsed) {
                            if (!DependencyIgnoreList.shouldIgnore(dep)) {
                                declaredDependencies.add(dep);
                            }
                        }
                    }
                }
            }
            System.out.println("Parsed " + declaredDependencies.size() + " declared dependencies from build files.");

            // Filter out plugins
            declaredDependencies.removeIf(dep ->
                    dep.getName().endsWith("-plugin") ||
                    dep.getName().contains("-maven-plugin")
            );

            // Step 4: Compare declared vs installed
            DynamicDetector detector = new DynamicDetector();
            List<DynamicDetectionResult> results = new ArrayList<>();

            for (Dependency declared : declaredDependencies) {
                VersionType versionType = detector.detect(declared, installedVersionsByName);
                String installedVersion = installedVersionsByName.get(declared.getName());

                Path relativePath = Path.of(projectPath).relativize(
                        buildFiles.stream()
                                .filter(f -> parsers.stream().anyMatch(p -> p.supports(f)))
                                .findFirst().orElse(Path.of(projectPath)));
                String sourceFile = declared.getBuildFileType().toString();
                String sourceProject = Path.of(projectPath).toAbsolutePath().getFileName().toString();

                results.add(new DynamicDetectionResult(
                        declared,
                        installedVersion != null ? installedVersion : "N/A",
                        versionType,
                        sourceFile,
                        sourceProject,
                        sourceProject
                ));
            }

            // Step 5: Print results
            System.out.println("\n========== DYNAMIC DETECTION RESULTS ==========\n");
            System.out.printf("%-45s %-15s %-15s %-10s%n", "DEPENDENCY", "DECLARED", "INSTALLED", "RESULT");
            System.out.println("-".repeat(90));
            for (DynamicDetectionResult result : results) {
                System.out.printf("%-45s %-15s %-15s %-10s%n",
                        result.declaredDependency().getName(),
                        result.declaredDependency().getVersion(),
                        result.installedVersion(),
                        result.versionType());
            }
            System.out.println("\nTotal: " + results.size() + " dependencies analyzed.");

        } catch (Exception e) {
            System.err.println("Dynamic detection failed: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
