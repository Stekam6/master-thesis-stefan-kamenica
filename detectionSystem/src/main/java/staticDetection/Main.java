package staticDetection;

import dynamicDetection.detection.PluginFilter;
import evaluation.EvaluationMain;
import staticDetection.cache.CacheMissTracker;
import staticDetection.cache.CacheMode;
import staticDetection.cli.StaticDetectorCliOptions;
import staticDetection.detection.*;
import staticDetection.reporting.CsvExporter;
import staticDetection.reporting.ExcelExporter;
import staticDetection.reporting.ProjectSummaryPrinter;
import staticDetection.loading.FileLoader;
import staticDetection.model.Dependency;
import staticDetection.model.DetectionResult;
import staticDetection.model.VersionType;
import staticDetection.parsing.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Main {

    public static void main(String[] args) throws Exception {
        // Cache configuration (CLI > ENV > defaults)
        StaticDetectorCliOptions options = StaticDetectorCliOptions.parse(args);

        boolean verbose = options.verbose();
        //Block for debugging, per default commented out
        /*
        AbstractMavenGradleDetector.setDebugEnabled(verbose);
        AbstractMavenGradleDetector.setUnknownLoggingEnabled(verbose);
        AbstractPlatformDetector.setDebugEnabled(verbose);
        AbstractPlatformDetector.setUnknownLoggingEnabled(verbose);
        */
        AbstractMavenGradleDetector.configureCache(options.cache(), options.cacheMode());
        AbstractPlatformDetector.configureCache(options.cache(), options.cacheMode());
        System.out.println("Cache mode: " + options.cacheMode()
                + (options.cacheFile() != null
                    ? " | cache file: " + options.cacheFile()
                    : " | cache file: <default>"));

        // Persist any newly recorded entries when the JVM shuts down (RECORD mode).
        Runtime.getRuntime().addShutdownHook(new Thread(options.cache()::flush, "cache-flush"));

        // Dataset location: ENV DATASET_DIR overrides default "dataset".
        String folderPath = System.getenv().getOrDefault("DATASET_DIR", "dataset");
        List<Path> files = FileLoader.loadFiles(folderPath);
        System.out.println("Files loaded from " + folderPath);

        // Output location: ENV RESULTS_DIR overrides default "." (current working dir).
        Path resultsDir = Path.of(System.getenv().getOrDefault("RESULTS_DIR", "results"));
        java.nio.file.Files.createDirectories(resultsDir);

        List<BuildFileParser> parsers = List.of(
                new MavenPomParser(),
                new RequirementsTxtParser(),
                new BuildGradleParser(),
                new PackageJsonParser(),
                new CsprojParser(),
                new GitlabParser(),
                new GithubParser()
        );

        // Build-tool plugins (only Maven + Gradle) are excluded from detection results
        PluginFilter pluginFilter = new PluginFilter();
        pluginFilter.initialize(files);
        DetectorGateway gateway = new DetectorGateway(pluginFilter);
        List<DetectionResult> results = new ArrayList<>();
        // Cache misses grouped per top-level source project (LOOKUP mode only).
        Map<String, List<CacheMissTracker.Miss>> missesByProject = new LinkedHashMap<>();

        for (Path file : files) {
            if (verbose) System.out.println("Processing file: " + file.getFileName());
            Path relativePath = Path.of(folderPath).relativize(file);
            String sourceProject = relativePath.getName(0).toString();
            String projectFolder = relativePath.getNameCount() > 2
                    ? relativePath.getParent().getFileName().toString()
                    : sourceProject;

            for (BuildFileParser parser : parsers) {
                if (parser.supports(file)) {
                    List<Dependency> dependencies = parser.parse(file);
                    for (Dependency d : dependencies) {
                        VersionType type = gateway.detect(d);
                        if (type == null) {
                            continue;
                        }
                        results.add(new DetectionResult(d, type, file.getFileName().toString(), sourceProject, projectFolder));
                    }
                }
            }

            // Drain any cache misses recorded while processing this file and report them immediately with the project context.
            if (options.cacheMode() == CacheMode.LOOKUP) {
                List<CacheMissTracker.Miss> pending = CacheMissTracker.drainPending();
                if (!pending.isEmpty()) {
                    for (CacheMissTracker.Miss m : pending) {
                        System.err.println("[CACHE-MISS][project=" + sourceProject + "][file="
                                + file.getFileName() + "] " + m + " -> N/A (lookup mode)");
                    }
                    missesByProject.computeIfAbsent(sourceProject, k -> new ArrayList<>()).addAll(pending);
                }
            }
        }

        String outputPath = resultsDir.resolve("static-detection-results.xlsx").toString();
        ExcelExporter exporter = new ExcelExporter();
        exporter.export(results, outputPath);
        System.out.println("Results exported to " + outputPath);

        String csvOutputPath = resultsDir.resolve("static-detection-results.csv").toString();
        new CsvExporter().export(results, csvOutputPath);
        System.out.println("Results exported to " + csvOutputPath);

        // Per-project console summary (with optional --verbose details).
        new ProjectSummaryPrinter().print(results, verbose);

        // Persist new entries explicitly (in addition to the shutdown hook).
        options.cache().flush();

        // Run automatic evaluation against ground-truth files (if present)
        EvaluationMain.runFor("static");

        // Final aggregated cache-miss report (only meaningful in LOOKUP mode).
        if (options.cacheMode() == CacheMode.LOOKUP) {
            CacheMissTracker.printReport(missesByProject);
        }
    }

}
