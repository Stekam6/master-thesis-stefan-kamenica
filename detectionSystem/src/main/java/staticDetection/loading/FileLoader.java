package staticDetection.loading;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

public class FileLoader {

    public static List<Path> loadFiles(String rootFolder) throws IOException {
        return Files.walk(Path.of(rootFolder))
                .filter(Files::isRegularFile)
                .filter(FileLoader::isSupportedBuildFile)
                .collect(Collectors.toList());
    }


    public static List<String> readAllLines(Path path) throws IOException {
        return Files.readAllLines(path);
    }

    private static boolean isSupportedBuildFile(Path path) {
        String name = path.getFileName().toString().toLowerCase();

        return name.equals("pom.xml")
                || name.equals("build.gradle")
                || name.equals("requirements.txt")
                || name.equals("package.json")
                || name.endsWith(".csproj")
                || name.endsWith(".yml")
                || name.endsWith(".yaml");
    }
}
