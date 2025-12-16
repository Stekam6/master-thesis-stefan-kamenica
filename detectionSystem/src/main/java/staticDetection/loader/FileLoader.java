package staticDetection.loader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

public class FileLoader {

    public static List<Path> loadFiles(String projectPath) throws IOException {
        return Files.walk(Path.of(projectPath))
                .filter(Files::isRegularFile)
                .collect(Collectors.toList());
    }

    public static List<String> readAllLines(Path path) throws IOException {
        return Files.readAllLines(path);
    }

}
