package dynamicDetection;

import dynamicDetection.detection.BuildFileScanner;
import dynamicDetection.detection.DynamicDetectionResult;
import dynamicDetection.detection.PythonNameNormalizer;
import dynamicDetection.lightDetection.LightDynamicDetector;
import dynamicDetection.sbom.SbomFileLoader;
import dynamicDetection.sbom.SbomParser;
import staticDetection.model.Dependency;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;


// Orchestrates the light (heuristic) dynamic detection pipeline for a single project
// directory or for a batch of project directories under a root folder.
// Mirrors DynamicDetectionRunner but delegates the comparison step to LightDynamicDetector.
public class LightDynamicDetectionRunner {

    private final SbomFileLoader sbomFileLoader;
    private final SbomParser sbomParser;
    private final BuildFileScanner buildFileScanner;
    private final LightDynamicDetector lightDynamicDetector;

    public LightDynamicDetectionRunner() {
        this(
                new SbomFileLoader(),
                new SbomParser(),
                new BuildFileScanner(),
                new LightDynamicDetector()
        );
    }

    LightDynamicDetectionRunner(SbomFileLoader sbomFileLoader,
                                SbomParser sbomParser,
                                BuildFileScanner buildFileScanner,
                                LightDynamicDetector lightDynamicDetector) {
        this.sbomFileLoader = sbomFileLoader;
        this.sbomParser = sbomParser;
        this.buildFileScanner = buildFileScanner;
        this.lightDynamicDetector = lightDynamicDetector;
    }

    // Determines which directories should be treated as projects.
    // If rootPath contains a sbom-output.json it is treated as a single project.
    // Otherwise, all direct subdirectories of rootPath are treated as projects.
    public List<Path> resolveProjectDirs(Path rootPath) throws IOException {
        if (!Files.isDirectory(rootPath)) {
            throw new IOException("Root path is not a directory: " + rootPath.toAbsolutePath());
        }
        Path sbomAtRoot = rootPath.resolve(SbomFileLoader.SBOM_FILE_NAME);
        if (Files.isRegularFile(sbomAtRoot)) {
            return List.of(rootPath);
        }
        try (Stream<Path> entries = Files.list(rootPath)) {
            return entries.filter(Files::isDirectory)
                    .sorted()
                    .collect(Collectors.toList());
        }
    }

    // Runs the light dynamic detection pipeline for all project directories under rootPath.
    // Per-project failures are logged and skipped
    public List<DynamicDetectionResult> runForAll(Path rootPath) throws IOException {
        List<Path> projectDirs = resolveProjectDirs(rootPath);
        if (projectDirs.isEmpty()) {
            System.err.println("No project directories found under: " + rootPath.toAbsolutePath());
            return List.of();
        }
        System.out.println("Discovered " + projectDirs.size() + " project(s) to analyze.");

        List<DynamicDetectionResult> all = new ArrayList<>();
        int processed = 0;
        int skipped = 0;

        for (Path projectDir : projectDirs) {
            System.out.println("\n--- Project: " + projectDir.getFileName() + " ---");
            try {
                List<DynamicDetectionResult> projectResults = runForProject(projectDir);
                all.addAll(projectResults);
                processed++;
                System.out.println("Project '" + projectDir.getFileName() + "': "
                        + projectResults.size() + " dependencies analyzed.");
            } catch (java.nio.file.NoSuchFileException missing) {
                System.err.println("Skipping '" + projectDir.getFileName()
                        + "': " + missing.getMessage());
                skipped++;
            } catch (Exception perProject) {
                System.err.println("Skipping '" + projectDir.getFileName()
                        + "' due to error: " + perProject.getMessage());
                perProject.printStackTrace();
                skipped++;
            }
        }

        System.out.println("Summary: processed=" + processed
                + ", skipped=" + skipped
                + ", totalDependencies=" + all.size());
        return all;
    }

    // Runs the light dynamic detection pipeline for a single project directory.
    public List<DynamicDetectionResult> runForProject(Path projectDir) throws Exception {
        // Step 1: Load pre-generated SBOM file (produced by the CI/CD pipeline)
        String sbomJson = sbomFileLoader.load(projectDir);
        System.out.println("SBOM file loaded. Content length: " + sbomJson.length() + " characters.");

        // Step 2: Parse SBOM output → installed dependencies
        List<Dependency> installedDependencies = sbomParser.parse(sbomJson);
        System.out.println("Parsed " + installedDependencies.size() + " installed dependencies from SBOM.");

        Map<String, String> installedVersionsByName = installedDependencies.stream()
                .collect(Collectors.toMap(
                        PythonNameNormalizer::normalize,
                        Dependency::getVersion,
                        (existing, duplicate) -> existing));

        // Step 3: Discover build files for this project only (no structured parsing in light mode)
        List<Path> buildFiles = buildFileScanner.scan(projectDir.toString());
        System.out.println("Found " + buildFiles.size() + " build files.");

        // Step 4: Heuristic line-by-line detection scoped to this project
        return lightDynamicDetector.detect(
                buildFiles,
                installedVersionsByName,
                projectDir.toString()
        );
    }
}
