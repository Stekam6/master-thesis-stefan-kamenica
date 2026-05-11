package dynamicDetection.sbom;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

public class SbomFileLoader {

    public static final String SBOM_FILE_NAME = "sbom-output.json";

    public String load(Path projectDir) throws IOException {
        if (projectDir == null) {
            throw new IllegalArgumentException("projectDir must not be null.");
        }

        Path sbomFile = resolveSbomFile(projectDir);
        if (!Files.exists(sbomFile)) {
            throw new NoSuchFileException(
                    "SBOM file not found: " + sbomFile.toAbsolutePath()
                            + ". Run the pipeline first to generate '" + SBOM_FILE_NAME + "'."
            );
        }
        if (!Files.isRegularFile(sbomFile)) {
            throw new IOException("SBOM path is not a regular file: " + sbomFile.toAbsolutePath());
        }

        return Files.readString(sbomFile, StandardCharsets.UTF_8);
    }

    public Path resolveSbomFile(Path projectDir) {
        return projectDir.resolve(SBOM_FILE_NAME);
    }
}
