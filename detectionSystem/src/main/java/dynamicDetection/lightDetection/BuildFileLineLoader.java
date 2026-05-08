package dynamicDetection.lightDetection;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BuildFileLineLoader {

    private BuildFileLineLoader() {
    }

    static Map<Path, List<String>> load(List<Path> buildFiles) {
        Map<Path, List<String>> fileLines = new HashMap<>();
        for (Path file : buildFiles) {
            try {
                List<String> raw = Files.readAllLines(file, StandardCharsets.UTF_8);
                String fileName = file.getFileName().toString().toLowerCase();
                boolean isPom = fileName.equals("pom.xml");
                boolean isGradle = fileName.equals("build.gradle");

                // Heuristic plugin-block skip state (Maven/Gradle only).
                int mavenPluginDepth = 0;
                boolean inGradlePluginBlock = false;
                int gradleBraceDepth = 0;

                List<String> filtered = new ArrayList<>(raw.size());
                for (String line : raw) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty()) continue;
                    if (trimmed.startsWith("#") || trimmed.startsWith("//") || trimmed.startsWith("<!--")) continue;

                    if (isPom) {
                        boolean opens = containsAny(trimmed, "<plugins>", "<pluginManagement", "<reporting", "<plugin>");
                        boolean closes = containsAny(trimmed, "</plugins>", "</pluginManagement>", "</reporting>", "</plugin>");
                        if (opens && !closes) mavenPluginDepth++;
                        boolean skip = mavenPluginDepth > 0 || (opens && closes);
                        if (closes && !opens && mavenPluginDepth > 0) mavenPluginDepth--;
                        if (skip) continue;
                    } else if (isGradle) {
                        if (!inGradlePluginBlock
                                && (trimmed.startsWith("plugins")
                                || trimmed.startsWith("buildscript")
                                || trimmed.startsWith("pluginManagement"))
                                && trimmed.contains("{")) {
                            inGradlePluginBlock = true;
                            gradleBraceDepth = countChar(trimmed, '{') - countChar(trimmed, '}');
                            continue;
                        }
                        if (inGradlePluginBlock) {
                            gradleBraceDepth += countChar(trimmed, '{') - countChar(trimmed, '}');
                            if (gradleBraceDepth <= 0) {
                                inGradlePluginBlock = false;
                                gradleBraceDepth = 0;
                            }
                            continue;
                        }
                        if (trimmed.startsWith("apply plugin")) continue;
                    }

                    filtered.add(line);
                }
                fileLines.put(file, filtered);
            } catch (IOException e) {
                System.err.println("Warning: could not read build file " + file + " (" + e.getMessage() + "), skipping.");
            }
        }
        return fileLines;
    }

    private static boolean containsAny(String s, String... needles) {
        for (String n : needles) {
            if (s.contains(n)) return true;
        }
        return false;
    }

    private static int countChar(String s, char c) {
        int count = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == c) count++;
        }
        return count;
    }
}
