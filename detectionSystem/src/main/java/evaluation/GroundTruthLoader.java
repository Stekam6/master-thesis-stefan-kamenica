package evaluation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;



public class GroundTruthLoader {

    private static final String FILE_NAME = "ground-truth.csv";
    private static final String DELIMITER = ";";
    private static final List<String> EXPECTED_HEADER =
            List.of("projectFolder", "sourceFile", "dependency", "version", "classification");


     // Scans projectsRoot for first-level subdirectories and loads each
     // ground-truth.csv that exists. Projects without a ground-truth file are silently skipped.
    public Map<String, List<Entry>> loadAll(Path projectsRoot) throws IOException {
        Map<String, List<Entry>> result = new LinkedHashMap<>();
        if (!Files.isDirectory(projectsRoot)) {
            return result;
        }
        try (Stream<Path> projects = Files.list(projectsRoot)) {
            List<Path> sorted = projects
                    .filter(Files::isDirectory)
                    .sorted()
                    .toList();
            for (Path projectDir : sorted) {
                Path gt = projectDir.resolve(FILE_NAME);
                if (Files.isRegularFile(gt)) {
                    result.put(projectDir.getFileName().toString(), loadProject(gt));
                }
            }
        }
        return result;
    }

    public List<Entry> loadProject(Path groundTruthCsv) throws IOException {
        List<String> lines = Files.readAllLines(groundTruthCsv);
        List<Entry> entries = new ArrayList<>();
        boolean headerSeen = false;
        int lineNumber = 0;

        for (String raw : lines) {
            lineNumber++;
            String line = raw.strip();
            // Strip UTF-8 BOM if present (Excel adds it on CSV export)
            if (!line.isEmpty() && line.charAt(0) == '\uFEFF') {
                line = line.substring(1);
            }
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (!headerSeen) {
                validateHeader(line, groundTruthCsv, lineNumber);
                headerSeen = true;
                continue;
            }
            entries.add(parseRow(line, groundTruthCsv, lineNumber));
        }

        if (!headerSeen) {
            throw new IllegalArgumentException(
                    "Ground-truth file has no header: " + groundTruthCsv);
        }
        return entries;
    }

    private static void validateHeader(String line, Path file, int lineNumber) {
        String[] cols = line.split(DELIMITER, -1);
        if (cols.length < EXPECTED_HEADER.size()) {
            throw new IllegalArgumentException(
                    "Invalid header in " + file + " (line " + lineNumber + "): expected "
                            + String.join(DELIMITER, EXPECTED_HEADER) + " but got: " + line);
        }
        for (int i = 0; i < EXPECTED_HEADER.size(); i++) {
            if (!cols[i].trim().equalsIgnoreCase(EXPECTED_HEADER.get(i))) {
                throw new IllegalArgumentException(
                        "Invalid header in " + file + " (line " + lineNumber + "): column "
                                + (i + 1) + " must be '" + EXPECTED_HEADER.get(i)
                                + "' but was '" + cols[i].trim() + "'");
            }
        }
    }

    private static Entry parseRow(String line, Path file, int lineNumber) {
        String[] cols = line.split(DELIMITER, -1);
        if (cols.length < EXPECTED_HEADER.size()) {
            throw new IllegalArgumentException(
                    "Malformed row in " + file + " (line " + lineNumber + "): expected at least "
                            + EXPECTED_HEADER.size() + " columns but got " + cols.length + ": " + line);
        }
        String projectFolder = cols[0].trim();
        String sourceFile = cols[1].trim();
        String dependency = cols[2].trim();
        // cols[3] = version — read but not stored (documentation only)
        String classificationRaw = cols[4].trim();
        Classification classification = Classification.fromString(classificationRaw);
        if (classification == Classification.UNKNOWN) {
            throw new IllegalArgumentException(
                    "Invalid ground-truth classification in " + file + " (line " + lineNumber
                            + "): UNKNOWN is not allowed in ground truth (only FUZZY or PINNED)");
        }
        return new Entry(projectFolder, sourceFile, dependency, classification);
    }
}
