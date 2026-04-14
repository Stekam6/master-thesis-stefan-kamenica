package dynamicDetection.reporting;

import dynamicDetection.detection.DynamicDetectionResult;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.io.FileInputStream;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DynamicExcelExporterTest {

    @TempDir
    Path tempDir;

    @Test
    void exportWritesPinnedAndFuzzyResults() throws Exception {
        Dependency pinned = new Dependency(Language.JAVA, BuildFileType.POM_XML, "org.slf4j:slf4j-api", "2.0.17", VersionType.PINNED);
        Dependency fuzzy = new Dependency(Language.JAVA, BuildFileType.BUILD_GRADLE, "org.bouncycastle:bcprov-jdk18on", "1.72", VersionType.FUZZY);

        List<DynamicDetectionResult> results = List.of(
                new DynamicDetectionResult(pinned, "2.0.17", VersionType.PINNED, "pom.xml", "my-project", "my-project"),
                new DynamicDetectionResult(fuzzy, "1.72.1", VersionType.FUZZY, "build.gradle", "my-project", "sub-module")
        );

        String filePath = tempDir.resolve("test-output.xlsx").toString();
        new DynamicExcelExporter().export(results, filePath);

        try (Workbook workbook = new XSSFWorkbook(new FileInputStream(filePath))) {
            Sheet sheet = workbook.getSheetAt(0);

            // Header row
            Row header = sheet.getRow(0);
            assertEquals("Source File", header.getCell(0).getStringCellValue());
            assertEquals("Declared Version", header.getCell(6).getStringCellValue());
            assertEquals("Installed Version", header.getCell(7).getStringCellValue());
            assertEquals("Classification", header.getCell(9).getStringCellValue());

            // Pinned row
            Row row1 = sheet.getRow(1);
            assertEquals("pom.xml", row1.getCell(0).getStringCellValue());
            assertEquals("org.slf4j:slf4j-api", row1.getCell(5).getStringCellValue());
            assertEquals("2.0.17", row1.getCell(6).getStringCellValue());
            assertEquals("2.0.17", row1.getCell(7).getStringCellValue());
            assertEquals("PINNED", row1.getCell(8).getStringCellValue());
            assertEquals("PINNED", row1.getCell(9).getStringCellValue());

            // Fuzzy row
            Row row2 = sheet.getRow(2);
            assertEquals("build.gradle", row2.getCell(0).getStringCellValue());
            assertEquals("org.bouncycastle:bcprov-jdk18on", row2.getCell(5).getStringCellValue());
            assertEquals("1.72", row2.getCell(6).getStringCellValue());
            assertEquals("1.72.1", row2.getCell(7).getStringCellValue());
            assertEquals("FUZZY", row2.getCell(8).getStringCellValue());
            assertEquals("FUZZY", row2.getCell(9).getStringCellValue());
        }
    }
}
