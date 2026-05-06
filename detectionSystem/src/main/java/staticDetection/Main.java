package staticDetection;

import dynamicDetection.detection.PluginFilter;
import staticDetection.detection.*;
import staticDetection.model.BuildFileType;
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
                    //if (file.getFileName().toString().endsWith(".csproj")) {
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
                //}
            } //else {
            //  System.out.println("File not supported by parser.");
            }


            String outputPath = "detection-results.xlsx";
            ExcelExporter exporter = new ExcelExporter();
            exporter.export(results, outputPath);
            System.out.println("Results exported to " + outputPath);

            String csvOutputPath = "detection-results.csv";
            new CsvExporter().export(results, csvOutputPath);
            System.out.println("Results exported to " + csvOutputPath);
        }
    }
//}

        /*
        System.out.println("\n================ PARSER TEST MODE ================\n");
        for (Path file : files) {
            for (BuildFileParser parser : parsers) {
                if (parser.supports(file)) {
                    System.out.println("Parsed by " + parser.getClass().getSimpleName() + ": " + file.getFileName());

                    List<Dependency> deps = parser.parse(file);

                    for (Dependency d : deps) {
                        //if (d.getLanguage() == Language.JAVA) {
                            System.out.println("  " + d);
                        //}
                    }
                }
            }
        }

    }
}*/
