package dynamicDetection.reporting;

import dynamicDetection.detection.DynamicDetectionResult;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class DynamicCsvExporter implements DynamicResultExporter {

    private static final String[] HEADERS = {
            "Source File", "Source Project", "Project Folder",
            "Language", "Build File Type", "Name",
            "Declared Version", "Installed Version",
            "Version Type", "Classification"
    };

    public void export(List<DynamicDetectionResult> results, String filePath) throws IOException {
        CSVFormat format = CSVFormat.RFC4180.builder()
                .setHeader(HEADERS)
                .setDelimiter(';')
                .setRecordSeparator("\n")
                .build();

        try (BufferedWriter writer = Files.newBufferedWriter(
                Path.of(filePath), StandardCharsets.UTF_8);
             CSVPrinter printer = new CSVPrinter(writer, format)) {

            for (DynamicDetectionResult result : results) {
                Dependency d = result.declaredDependency();
                printer.printRecord(
                        result.sourceFile(),
                        result.sourceProject(),
                        result.projectFolder(),
                        String.valueOf(d.getLanguage()),
                        String.valueOf(d.getBuildFileType()),
                        d.getName(),
                        d.getVersion(),
                        result.installedVersion(),
                        String.valueOf(result.versionType()),
                        classify(result.versionType())
                );
            }
        }
    }

    private String classify(VersionType type) {
        return switch (type) {
            case PINNED -> "PINNED";
            case UNKNOWN -> "UNKNOWN";
            case UNPINNED, RANGE, LATEST, FUZZY -> "FUZZY";
        };
    }
}
