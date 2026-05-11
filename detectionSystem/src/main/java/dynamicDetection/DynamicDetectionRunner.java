package dynamicDetection;

import dynamicDetection.detection.BuildFileScanner;
import dynamicDetection.detection.DynamicDetectionResult;
import dynamicDetection.detection.DynamicDetector;
import dynamicDetection.detection.PluginFilter;
import dynamicDetection.detection.PythonNameNormalizer;
import dynamicDetection.sbom.SbomFileLoader;
import dynamicDetection.sbom.SbomParser;
import staticDetection.detection.PinnedDependencyPrefixes;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;
import staticDetection.parsing.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;


 // Orchestrates the dynamic detection pipeline for a single project directory or for a batch of project directories under a root folder.
 // Load pre-generated SBOM file sbom-output.json
 // Parse SBOM into installed dependencies
 // Scan and parse declared build files
 // Compare declared vs installed via DynamicDetector
public class DynamicDetectionRunner {

    private final SbomFileLoader sbomFileLoader;
    private final SbomParser sbomParser;
    private final BuildFileScanner buildFileScanner;
    private final List<BuildFileParser> parsers;

    public DynamicDetectionRunner() {
        this(
                new SbomFileLoader(),
                new SbomParser(),
                new BuildFileScanner(),
                List.of(
                        new MavenPomParser(),
                        new RequirementsTxtParser(),
                        new BuildGradleParser(),
                        new PackageJsonParser(),
                        new CsprojParser(),
                        new GitlabParser(),
                        new GithubParser()
                )
        );
    }

    DynamicDetectionRunner(SbomFileLoader sbomFileLoader,
                           SbomParser sbomParser,
                           BuildFileScanner buildFileScanner,
                           List<BuildFileParser> parsers) {
        this.sbomFileLoader = sbomFileLoader;
        this.sbomParser = sbomParser;
        this.buildFileScanner = buildFileScanner;
        this.parsers = parsers;
    }

     // Determines which directories should be treated as projects.
     // If rootpath contains a sbom-output.json it is treated as a single project.
     // Otherwise, all direct subdirectories of rootPath are treated as projects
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

    // Runs the full dynamic detection pipeline for all project directories under rootPath, per-project failures are logged and skipped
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

    //Runs the full dynamic detection pipeline for a single project directory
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

        // Step 3: Discover and parse declared dependencies for this project only
        List<Path> buildFiles = buildFileScanner.scan(projectDir.toString());
        System.out.println("Found " + buildFiles.size() + " build files.");

        PluginFilter pluginFilter = new PluginFilter();
        pluginFilter.initialize(buildFiles);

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
