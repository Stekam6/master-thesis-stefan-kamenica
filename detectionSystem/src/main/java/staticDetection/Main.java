package staticDetection;

import staticDetection.loader.FileLoader;
import staticDetection.model.Dependency;import staticDetection.parsing.BuildFileParser;
import staticDetection.parsing.BuildGradleParser;import staticDetection.parsing.MavenPomParser;
import staticDetection.parsing.RequirementsTxtParser;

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
                new BuildGradleParser()
        );

        for (Path file : files) {
            System.out.println("Processing file: " + file.getFileName());
            for (BuildFileParser parser : parsers) {
                if (parser.supports(file)) {
                    List<Dependency> dependencies = parser.parse(file);
                    System.out.println("Mapped dependencies:");
                    for (Dependency d : dependencies) {
                        System.out.println(d);
                    }
                } else {
                    System.out.println("File not supported by parser.");
                }
            }
        }
    }
}
