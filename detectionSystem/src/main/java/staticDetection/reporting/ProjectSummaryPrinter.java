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
            long pinned  = count(list, VersionType.PINNED);
            long fuzzy   = count(list, VersionType.FUZZY);
            long unknown = count(list, VersionType.UNKNOWN);

            System.out.println();
            System.out.println("Project: " + project);
            System.out.println("Results: " + pinned + " pinned, " + fuzzy + " fuzzy, " + unknown + " unknown");

            if (verbose) {
                printGroup("Pinned",  list, VersionType.PINNED);
                printGroup("Fuzzy",   list, VersionType.FUZZY);
                printGroup("Unknown", list, VersionType.UNKNOWN);
            }
        });
    }

    private long count(List<DetectionResult> list, VersionType type) {
        return list.stream().filter(r -> r.versionType() == type).count();
    }

    private void printGroup(String label, List<DetectionResult> list, VersionType type) {
        String items = list.stream()
                .filter(r -> r.versionType() == type)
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
