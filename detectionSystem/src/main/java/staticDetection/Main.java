package staticDetection;

import staticDetection.detection.DetectorGateway;import staticDetection.loading.FileLoader;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;import staticDetection.parsing.*;

import java.nio.file.Path;
import java.util.List;

public class Main {

    public static void main(String[] args) throws Exception {
        String folderPath = "projectsToBeLoaded";
        List<Path> files = FileLoader.loadFiles(folderPath);
        System.out.println("Files loaded from " + folderPath);

        List<BuildFileParser> parsers = List.of(
                new MavenPomParser(),
                new RequirementsTxtParser(),
                new BuildGradleParser(),
                new PackageJsonParser(),
                new CsprojParser()
        );

        DetectorGateway gateway = new DetectorGateway();

        for (Path file : files) {
            System.out.println("Processing file: " + file.getFileName());
            for (BuildFileParser parser : parsers) {
                if (parser.supports(file)) {
                    List<Dependency> dependencies = parser.parse(file);
                    //System.out.println("Mapped dependencies:");
                    for (Dependency d : dependencies) {
                        if (d.getLanguage() == Language.JAVA) {
                        //System.out.println(d);
                        VersionType type = gateway.detect(d);
                        System.out.println(d.getBuildFileType() + " - " + d.getName() + " @ " + d.getVersion() + " -> " + type);
                        }
                    }
                } else {
                    System.out.println("File not supported by parser.");
                }
            }
        }
    }
}
