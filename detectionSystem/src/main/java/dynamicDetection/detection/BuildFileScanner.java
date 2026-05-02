package dynamicDetection.detection;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;


public class BuildFileScanner {
    private static final Set<String> EXCLUDED_DIRECTORIES = Set.of(
            "node_modules",   // npm/pnpm/yarn installed packages
            "target",         // Maven build output
            "build",          // Gradle build output
            ".gradle",        // Gradle cache
            ".git",           // Git metadata
            "out",            // IntelliJ build output
            "bin",            // .NET build output
            "obj",            // .NET intermediate build output
            ".idea",          // IDE configuration
            "vendor",         // Go/PHP vendor dependencies
            "__pycache__",    // Python bytecode cache
            ".venv",          // Python virtual environment
            "venv",           // Python virtual environment
            "site-packages"   // Python installed packages
    );

    // Lock files are installed/resolved artifacts, not declared dependencies.
    private static final Set<String> LOCK_FILES = Set.of(
            "package-lock.json",
            "pnpm-lock.yaml",
            "yarn.lock",
            "poetry.lock",
            "pipfile.lock",
            "gemfile.lock",
            "composer.lock"
    );
    public List<Path> scan(String rootFolder) throws IOException {
        List<Path> buildFiles = new ArrayList<>();
        Files.walkFileTree(Path.of(rootFolder), new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (EXCLUDED_DIRECTORIES.contains(dir.getFileName().toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (isSupportedBuildFile(file)) {
                    buildFiles.add(file);
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return buildFiles;
    }

    private boolean isSupportedBuildFile(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        if (LOCK_FILES.contains(name)) {
            return false;
        }
        return name.equals("pom.xml")
                || name.equals("build.gradle")
                || name.equals("requirements.txt")
                || name.equals("package.json")
                || name.endsWith(".csproj");
               // || name.endsWith(".yml")
               // || name.endsWith(".yaml");
    }
}
