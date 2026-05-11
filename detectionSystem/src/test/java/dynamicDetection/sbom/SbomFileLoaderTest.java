package dynamicDetection.sbom;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SbomFileLoaderTest {

    @Test
    void loadReturnsFileContentWhenSbomExists(@TempDir Path projectDir) throws Exception {
        String expected = "{\"bomFormat\":\"CycloneDX\",\"components\":[]}";
        Files.writeString(projectDir.resolve(SbomFileLoader.SBOM_FILE_NAME), expected, StandardCharsets.UTF_8);

        SbomFileLoader loader = new SbomFileLoader();
        String actual = loader.load(projectDir);

        assertEquals(expected, actual);
    }

    @Test
    void loadThrowsNoSuchFileWhenSbomMissing(@TempDir Path projectDir) {
        SbomFileLoader loader = new SbomFileLoader();

        NoSuchFileException ex = assertThrows(NoSuchFileException.class, () -> loader.load(projectDir));
        assertTrue(ex.getMessage().contains(SbomFileLoader.SBOM_FILE_NAME));
    }

    @Test
    void loadThrowsWhenProjectDirIsNull() {
        SbomFileLoader loader = new SbomFileLoader();

        assertThrows(IllegalArgumentException.class, () -> loader.load(null));
    }

    @Test
    void resolveSbomFileReturnsPathInsideProjectDir(@TempDir Path projectDir) {
        SbomFileLoader loader = new SbomFileLoader();

        Path resolved = loader.resolveSbomFile(projectDir);

        assertEquals(projectDir.resolve(SbomFileLoader.SBOM_FILE_NAME), resolved);
    }
}
