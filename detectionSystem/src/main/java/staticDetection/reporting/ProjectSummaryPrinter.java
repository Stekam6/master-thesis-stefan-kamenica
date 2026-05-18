package staticDetection.reporting;

import staticDetection.model.DetectionResult;
import staticDetection.model.VersionType;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

public class ProjectSummaryPrinter {

    public void print(List<DetectionResult> results, boolean verbose) {
        if (results == null || results.isEmpty()) {
            System.out.println();
            System.out.println("No detection results to summarize.");
            return;
        }

        // Group by source project, sorted alphabetically for stable output.
        Map<String, List<DetectionResult>> byProject = results.stream()
                .collect(Collectors.groupingBy(
                        DetectionResult::sourceProject,
                        TreeMap::new,
                        Collectors.toList()));

        System.out.println();
        System.out.println("=== Detection Summary ===");

        byProject.forEach((project, list) -> {
            long pinned  = countBucket(list, "PINNED");
            long fuzzy   = countBucket(list, "FUZZY");
            long unknown = countBucket(list, "UNKNOWN");

            System.out.println();
            System.out.println("Project: " + project);
            System.out.println("Results: " + pinned + " pinned, " + fuzzy + " fuzzy, " + unknown + " unknown");

            if (verbose) {
                printGroup("Pinned",  list, "PINNED");
                printGroup("Fuzzy",   list, "FUZZY");
                printGroup("Unknown", list, "UNKNOWN");
            }
        });
    }

    private String bucket(VersionType type) {
        return switch (type) {
            case PINNED -> "PINNED";
            case UNKNOWN -> "UNKNOWN";
            case UNPINNED, RANGE, LATEST, FUZZY -> "FUZZY";
        };
    }

    private long countBucket(List<DetectionResult> list, String bucket) {
        return list.stream().filter(r -> bucket(r.versionType()).equals(bucket)).count();
    }

    private void printGroup(String label, List<DetectionResult> list, String bucket) {
        String items = list.stream()
                .filter(r -> bucket(r.versionType()).equals(bucket))
                .map(r -> formatDependency(r))
                .collect(Collectors.joining(", "));
        System.out.println(label + ": " + (items.isEmpty() ? "-" : items));
    }

    private String formatDependency(DetectionResult r) {
        String name = r.dependency().getName();
        String version = r.dependency().getVersion();
        if (version == null || version.isBlank()) {
            return name;
        }
        return name + "@" + version;
    }
}
