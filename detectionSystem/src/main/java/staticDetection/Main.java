package staticDetection;

import dynamicDetection.detection.PluginFilter;
import evaluation.EvaluationMain;
import staticDetection.cli.StaticDetectorCliOptions;
import staticDetection.detection.*;
import staticDetection.reporting.CsvExporter;
import staticDetection.reporting.ExcelExporter;
import staticDetection.loading.FileLoader;
import staticDetection.model.Dependency;
import staticDetection.model.DetectionResult;
import staticDetection.model.VersionType;
import staticDetection.parsing.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Main {

    public static void main(String[] args) throws Exception {
        AbstractMavenGradleDetector.setDebugEnabled(true);
        AbstractMavenGradleDetector.setUnknownLoggingEnabled(true);
        AbstractPlatformDetector.setDebugEnabled(true);
        AbstractPlatformDetector.setUnknownLoggingEnabled(true);

        // Cache configuration (CLI > ENV > defaults)
        StaticDetectorCliOptions options = StaticDetectorCliOptions.parse(args);
        AbstractMavenGradleDetector.configureCache(options.cache(), options.cacheMode());
        AbstractPlatformDetector.configureCache(options.cache(), options.cacheMode());
        System.out.println("Cache mode: " + options.cacheMode()
                + (options.cacheFile() != null
                    ? " | cache file: " + options.cacheFile()
                    : " | cache file: <default>"));

        // Persist any newly recorded entries when the JVM shuts down (RECORD mode).
        Runtime.getRuntime().addShutdownHook(new Thread(options.cache()::flush, "cache-flush"));

        String folderPath = "projectsToBeLoaded";
        List<Path> files = FileLoader.loadFiles(folderPath);
        System.out.println("Files loaded from " + folderPath);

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

        for (Path file : files) {
            System.out.println("Processing file: " + file.getFileName());
            for (BuildFileParser parser : parsers) {
                if (parser.supports(file)) {
                    List<Dependency> dependencies = parser.parse(file);
                    for (Dependency d : dependencies) {
                        VersionType type = gateway.detect(d);
                        if (type == null) {
                            System.out.println("IGNORED (self-configuring framework): " + d.getName());
                            continue;
                        }
                        System.out.println("Language: " + d.getLanguage() + " - " + "Build File Type: " + d.getBuildFileType() + " - " + d.getName() + " @ " + d.getVersion() + " -> " + type);
                        Path relativePath = Path.of(folderPath).relativize(file);
                        String sourceProject = relativePath.getName(0).toString();
                        String projectFolder = relativePath.getNameCount() > 2
                                ? relativePath.getParent().getFileName().toString()
                                : sourceProject;
                        results.add(new DetectionResult(d, type, file.getFileName().toString(), sourceProject, projectFolder));
                    }
                }
            }


            String outputPath = "detection-results.xlsx";
            ExcelExporter exporter = new ExcelExporter();
            exporter.export(results, outputPath);
            System.out.println("Results exported to " + outputPath);

            String csvOutputPath = "detection-results.csv";
            new CsvExporter().export(results, csvOutputPath);
            System.out.println("Results exported to " + csvOutputPath);
        }

        // Persist new entries explicitly (in addition to the shutdown hook).
        options.cache().flush();

        // Run automatic evaluation against ground-truth files (if present)
        EvaluationMain.runFor("static");
    }

}
