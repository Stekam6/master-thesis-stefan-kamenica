package dynamicDetection.reporting;

import dynamicDetection.detection.DynamicDetectionResult;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;

public class DynamicExcelExporter implements DynamicResultExporter {

    private static final String[] HEADERS = {
            "Source File", "Source Project", "Project Folder",
            "Language", "Build File Type", "Name",
            "Declared Version", "Installed Version",
            "Version Type", "Classification"
    };

    public void export(List<DynamicDetectionResult> results, String filePath) throws IOException {
        try (Workbook workbook = new XSSFWorkbook();
             FileOutputStream out = new FileOutputStream(filePath)) {

            Sheet sheet = workbook.createSheet("Dynamic Detection Results");
            createHeaderRow(sheet);

            for (int i = 0; i < results.size(); i++) {
                createDataRow(sheet, i + 1, results.get(i));
            }

            workbook.write(out);
        }
    }

    private void createHeaderRow(Sheet sheet) {
        Row header = sheet.createRow(0);
        for (int i = 0; i < HEADERS.length; i++) {
            header.createCell(i).setCellValue(HEADERS[i]);
        }
    }

    private void createDataRow(Sheet sheet, int rowIndex, DynamicDetectionResult result) {
        Dependency d = result.declaredDependency();
        Row row = sheet.createRow(rowIndex);
        row.createCell(0).setCellValue(result.sourceFile());
        row.createCell(1).setCellValue(result.sourceProject());
        row.createCell(2).setCellValue(result.projectFolder());
        row.createCell(3).setCellValue(String.valueOf(d.getLanguage()));
        row.createCell(4).setCellValue(String.valueOf(d.getBuildFileType()));
        row.createCell(5).setCellValue(d.getName());
        row.createCell(6).setCellValue(d.getVersion());
        row.createCell(7).setCellValue(result.installedVersion());
        row.createCell(8).setCellValue(String.valueOf(result.versionType()));
        row.createCell(9).setCellValue(classify(result.versionType()));
    }

    private String classify(VersionType type) {
        return switch (type) {
            case PINNED -> "PINNED";
            case UNKNOWN -> "UNKNOWN";
            case UNPINNED, RANGE, LATEST, FUZZY -> "FUZZY";
        };
    }
}
