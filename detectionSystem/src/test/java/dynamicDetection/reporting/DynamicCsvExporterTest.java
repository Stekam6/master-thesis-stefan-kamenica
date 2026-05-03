package dynamicDetection.reporting;

import dynamicDetection.detection.DynamicDetectionResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DynamicCsvExporterTest {

    @Test
    void exportsHeaderAndRowsInSameSchemaAsDynamicExcel(@TempDir Path tempDir) throws Exception {
        Dependency dep = new Dependency(
                Language.PYTHON, BuildFileType.REQUIREMENTS_TXT,
                "requests", "2.31.0", VersionType.PINNED);
        DynamicDetectionResult result = new DynamicDetectionResult(
                dep, "2.31.0", VersionType.PINNED,
                "requirements.txt", "demo-project", "demo-project");

        Path out = tempDir.resolve("dynamic-detection-results.csv");
        new DynamicCsvExporter().export(List.of(result), out.toString());

        List<String> lines = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertEquals(2, lines.size(), "expected header + 1 data row");
        assertEquals(
                "Source File,Source Project,Project Folder,Language,Build File Type,"
                        + "Name,Declared Version,Installed Version,Version Type,Classification",
                lines.get(0));
        assertEquals(
                "requirements.txt,demo-project,demo-project,PYTHON,REQUIREMENTS_TXT,"
                        + "requests,2.31.0,2.31.0,PINNED,PINNED",
                lines.get(1));
    }
}
