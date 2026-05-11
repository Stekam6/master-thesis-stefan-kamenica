package dynamicDetection;

import dynamicDetection.detection.BuildFileScanner;
import dynamicDetection.detection.DynamicDetectionResult;
import dynamicDetection.detection.DynamicDetector;
import dynamicDetection.detection.PluginFilter;
import dynamicDetection.detection.PythonNameNormalizer;
import dynamicDetection.reporting.DynamicCsvExporter;
import dynamicDetection.reporting.DynamicExcelExporter;
import dynamicDetection.sbom.SbomFileLoader;
import dynamicDetection.sbom.SbomParser;
import staticDetection.detection.PinnedDependencyPrefixes;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;
import staticDetection.parsing.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class Main {

    private static final String DEFAULT_PROJECTS_ROOT = "projectsToBeLoaded";

    public static void main(String[] args) {
        String rootArg = args.length > 0 ? args[0] : DEFAULT_PROJECTS_ROOT;
        Path rootPath = Path.of(rootArg);
        System.out.println("Scanning at: " + rootPath.toAbsolutePath());

        try {
            List<Path> projectDirs = resolveProjectDirs(rootPath);
            if (projectDirs.isEmpty()) {
                System.err.println("No project directories found under: " + rootPath.toAbsolutePath());
                return;
            }
            System.out.println("Discovered " + projectDirs.size() + " project(s) to analyze.");

            List<DynamicDetectionResult> allResults = new ArrayList<>();
            int processed = 0;
            int skipped = 0;

            for (Path projectDir : projectDirs) {
                System.out.println("\n--- Project: " + projectDir.getFileName() + " ---");
                try {
                    List<DynamicDetectionResult> projectResults = runForProject(projectDir);
                    allResults.addAll(projectResults);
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

            // Final aggregated export across all projects
            String excelOutputPath = "dynamic-detection-results.xlsx";
            new DynamicExcelExporter().export(allResults, excelOutputPath);
            System.out.println("\nDetection results exported to: " + excelOutputPath);

            String csvOutputPath = "dynamic-detection-results.csv";
            new DynamicCsvExporter().export(allResults, csvOutputPath);
            System.out.println("Detection results exported to: " + csvOutputPath);

            System.out.println("Summary: processed=" + processed
                    + ", skipped=" + skipped
                    + ", totalDependencies=" + allResults.size());

        } catch (Exception e) {
            System.err.println("Dynamic detection failed: " + e.getMessage());
            e.printStackTrace();
        }
    }

     // Determines which directories should be treated as projects.
     // If rootpath contains a sbom-output.json it is treated as a single project.
     // Othewise, all direct subdirectories of rootPath are treated as projects
    private static List<Path> resolveProjectDirs(Path rootPath) throws java.io.IOException {
        if (!Files.isDirectory(rootPath)) {
            throw new java.io.IOException("Root path is not a directory: " + rootPath.toAbsolutePath());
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


     //Runs the full dynamic detection pipeline for a single project directory
    private static List<DynamicDetectionResult> runForProject(Path projectDir) throws Exception {
        // Step 1: Load pre-generated SBOM file (produced by the CI/CD pipeline)
        SbomFileLoader sbomFileLoader = new SbomFileLoader();
        String sbomJson = sbomFileLoader.load(projectDir);
        System.out.println("SBOM file loaded. Content length: " + sbomJson.length() + " characters.");

        // Step 2: Parse SBOM output → installed dependencies
        SbomParser sbomParser = new SbomParser();
        List<Dependency> installedDependencies = sbomParser.parse(sbomJson);
        System.out.println("Parsed " + installedDependencies.size() + " installed dependencies from SBOM.");

        Map<String, String> installedVersionsByName = installedDependencies.stream()
                .collect(Collectors.toMap(
                        PythonNameNormalizer::normalize,
                        Dependency::getVersion,
                        (existing, duplicate) -> existing));

        // Step 3: Discover and parse declared dependencies for this project only
        BuildFileScanner scanner = new BuildFileScanner();
        List<Path> buildFiles = scanner.scan(projectDir.toString());
        System.out.println("Found " + buildFiles.size() + " build files.");

        PluginFilter pluginFilter = new PluginFilter();
        pluginFilter.initialize(buildFiles);
        List<BuildFileParser> parsers = List.of(
                new MavenPomParser(),
                new RequirementsTxtParser(),
                new BuildGradleParser(),
                new PackageJsonParser(),
                new CsprojParser(),
                new GithubParser(),
                new GitlabParser()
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
        Path projectAbs = projectDir.toAbsolutePath();
        String sourceProject = projectDir.getFileName() != null
                ? projectDir.getFileName().toString()
                : projectAbs.getFileName().toString();

        for (Map.Entry<Dependency, Path> entry : dependencyToFile.entrySet()) {
            Dependency declared = entry.getKey();
            Path file = entry.getValue();
            VersionType versionType;
            String installedVersion;
            if (PinnedDependencyPrefixes.isPinnedByName(declared.getName())) {
                versionType = VersionType.PINNED;
                String looked = detector.lookupInstalledVersion(declared, installedVersionsByName);
                installedVersion = looked != null ? looked : "N/A";
            } else {
                versionType = detector.detect(declared, installedVersionsByName);
                installedVersion = detector.lookupInstalledVersion(declared, installedVersionsByName);
            }

            String sourceFile = file.getFileName().toString();
            Path relativePath = projectAbs.relativize(file.toAbsolutePath());
            String projectFolder = relativePath.getNameCount() > 1 && relativePath.getParent() != null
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
        return results;
    }
}
