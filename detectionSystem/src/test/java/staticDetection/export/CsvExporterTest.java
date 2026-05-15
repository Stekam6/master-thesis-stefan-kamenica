package staticDetection.export;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.DetectionResult;
import staticDetection.model.Language;
import staticDetection.model.VersionType;
import staticDetection.reporting.CsvExporter;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvExporterTest {

    @Test
    void exportsHeaderAndRowsInSameSchemaAsExcel(@TempDir Path tempDir) throws Exception {
        Dependency dep = new Dependency(
                Language.JAVA, BuildFileType.POM_XML,
                "org.example:lib", "1.2.3", VersionType.PINNED);
        DetectionResult result = new DetectionResult(
                dep, VersionType.PINNED, "pom.xml", "demo-project", "demo-project");

        Path out = tempDir.resolve("detection-results.csv");
        new CsvExporter().export(List.of(result), out.toString());

        List<String> lines = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertEquals(2, lines.size(), "expected header + 1 data row");
        assertEquals(
                "Source File;Source Project;Project Folder;Language;Build File Type;"
                        + "Name;Version;Version Type;Classification",
                lines.get(0));
        assertEquals(
                "pom.xml;demo-project;demo-project;JAVA;POM_XML;"
                        + "org.example:lib;1.2.3;PINNED;PINNED",
                lines.get(1));
    }

    @Test
    void quotesFieldsContainingDelimiterAndQuotes(@TempDir Path tempDir) throws Exception {
        Dependency dep = new Dependency(
                Language.JAVA, BuildFileType.POM_XML,
                "name;with\"quote", "1.0", VersionType.UNKNOWN);
        DetectionResult result = new DetectionResult(
                dep, VersionType.UNKNOWN, "pom.xml", "p", "p");

        Path out = tempDir.resolve("q.csv");
        new CsvExporter().export(List.of(result), out.toString());

        String content = Files.readString(out, StandardCharsets.UTF_8);
        // RFC 4180: enclose in quotes, escape inner quote by doubling
        assertTrue(content.contains("\"name;with\"\"quote\""),
                "field with delimiter and quote must be RFC 4180 quoted, but was: " + content);
    }

    @Test
    void classifiesFuzzyVersionTypesConsistentlyWithExcel(@TempDir Path tempDir) throws Exception {
        Dependency dep = new Dependency(
                Language.JAVA, BuildFileType.POM_XML, "lib", "^1.0", VersionType.RANGE);
        DetectionResult result = new DetectionResult(
                dep, VersionType.RANGE, "pom.xml", "p", "p");

        Path out = tempDir.resolve("c.csv");
        new CsvExporter().export(List.of(result), out.toString());

        String dataLine = Files.readAllLines(out, StandardCharsets.UTF_8).get(1);
        assertTrue(dataLine.endsWith(";RANGE;FUZZY"),
                "RANGE must be classified as FUZZY, line was: " + dataLine);
    }
}
