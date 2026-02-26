package staticDetection.export;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import staticDetection.model.*;
import staticDetection.reporting.ExcelExporter;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ExcelExporterTest {

    @TempDir
    Path tempDir;

    @Test
    void exportsSingleResultWithCorrectHeaderAndData() throws Exception {
        Path outputFile = tempDir.resolve("test_results.xlsx");

        Dependency dep = new Dependency(Language.JAVA, BuildFileType.POM_XML, "org.example:lib", "1.2.3", VersionType.UNKNOWN);
        DetectionResult result = new DetectionResult(dep, VersionType.PINNED, "test source file", "TestProject", "TestProject");

        ExcelExporter exporter = new ExcelExporter();
        exporter.export(List.of(result), outputFile.toString());

        assertTrue(outputFile.toFile().exists());

        try (Workbook workbook = new XSSFWorkbook(outputFile.toFile())) {
            Sheet sheet = workbook.getSheetAt(0);

            // Header row
            Row header = sheet.getRow(0);
            assertEquals("Source File", header.getCell(0).getStringCellValue());
            assertEquals("Source Project", header.getCell(1).getStringCellValue());
            assertEquals("Project Folder", header.getCell(2).getStringCellValue());
            assertEquals("Language", header.getCell(3).getStringCellValue());
            assertEquals("Build File Type", header.getCell(4).getStringCellValue());
            assertEquals("Name", header.getCell(5).getStringCellValue());
            assertEquals("Version", header.getCell(6).getStringCellValue());
            assertEquals("Version Type", header.getCell(7).getStringCellValue());
            assertEquals("Classification", header.getCell(8).getStringCellValue());


            // Data row
            Row dataRow = sheet.getRow(1);
            assertEquals("test source file", dataRow.getCell(0).getStringCellValue());
            assertEquals("TestProject", dataRow.getCell(1).getStringCellValue());
            assertEquals("TestProject", dataRow.getCell(2).getStringCellValue());
            assertEquals("JAVA", dataRow.getCell(3).getStringCellValue());
            assertEquals("POM_XML", dataRow.getCell(4).getStringCellValue());
            assertEquals("org.example:lib", dataRow.getCell(5).getStringCellValue());
            assertEquals("1.2.3", dataRow.getCell(6).getStringCellValue());
            assertEquals("PINNED", dataRow.getCell(7).getStringCellValue());
            assertEquals("PINNED", dataRow.getCell(8).getStringCellValue());

        }
    }

    @Test
    void exportsMultipleResults() throws Exception {
        Path outputFile = tempDir.resolve("test_multi.xlsx");

        List<DetectionResult> results = List.of(
                new DetectionResult(new Dependency(Language.JAVA, BuildFileType.POM_XML, "lib-a", "1.0", VersionType.UNKNOWN), VersionType.PINNED, "TestsourceFile", "ProjectA", "ProjectA"),
                new DetectionResult(new Dependency(Language.PYTHON, BuildFileType.REQUIREMENTS_TXT, "lib-b", ">=2.0", VersionType.UNKNOWN), VersionType.UNPINNED, "TestsourceFile", "ProjectB", "subFolder")
        );

        ExcelExporter exporter = new ExcelExporter();
        exporter.export(results, outputFile.toString());

        try (Workbook workbook = new XSSFWorkbook(outputFile.toFile())) {
            Sheet sheet = workbook.getSheetAt(0);
            assertEquals(2, sheet.getLastRowNum()); // header + 2 data rows = rows 0,1,2
            assertEquals("lib-b", sheet.getRow(2).getCell(5).getStringCellValue());
            assertEquals("UNPINNED", sheet.getRow(2).getCell(7).getStringCellValue());
            assertEquals("FUZZY", sheet.getRow(2).getCell(8).getStringCellValue());
            assertEquals("subFolder", sheet.getRow(2).getCell(2).getStringCellValue());
            assertEquals("ProjectB", sheet.getRow(2).getCell(1).getStringCellValue());
        }
    }
}
