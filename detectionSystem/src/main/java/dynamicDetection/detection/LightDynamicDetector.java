package dynamicDetection.detection;

import staticDetection.detection.DependencyIgnoreList;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public class LightDynamicDetector {

    private static final String BOUNDARY = "A-Za-z0-9_.\\-";

    private static final Pattern VERSION_TOKEN = Pattern.compile(
            "(?<![A-Za-z0-9_.\\-])(?:\\^|~|>=|<=|==|=|>|<)?\\d+(?:\\.\\d+){0,3}(?:[._-][A-Za-z0-9]+)*(?![A-Za-z0-9_.\\-])"
    );

    public List<DynamicDetectionResult> detect(
            List<Path> buildFiles,
            Map<String, String> installedVersionsByName,
            String projectPath
    ) throws IOException {

        // Pre-load all build files once: Path -> non-comment lines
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

        Path projectRoot = Path.of(projectPath).toAbsolutePath();
        List<DynamicDetectionResult> results = new ArrayList<>();

        for (Map.Entry<String, String> installed : installedVersionsByName.entrySet()) {
            String name = installed.getKey();
            String installedVersion = installed.getValue();
            if (name == null || name.isBlank()) continue;

            Pattern namePattern = isolatedPattern(name);
            // For Maven names of form "group:artifact" the SBOM uses a colon-joined name,
            // but pom.xml splits groupId and artifactId across separate lines.
            // Fall back to matching the artifact part alone in that case.
            int colonIdx = name.indexOf(':');
            Pattern artifactPattern = (colonIdx > 0 && colonIdx < name.length() - 1)
                    ? isolatedPattern(name.substring(colonIdx + 1))
                    : null;

            // Dependencies whose name matches the pinned-by-default list (e.g.
            // "org.springframework") are classified directly as PINNED without
            // any version extraction/comparison and without searching the
            // build files.
            if (DependencyIgnoreList.isPinnedByName(name)) {
                results.add(buildPinnedByNameResult(name, installedVersion, projectRoot));
                continue;
            }

            // Emit one result per (file, dependency) hit.
            for (Map.Entry<Path, List<String>> entry : fileLines.entrySet()) {
                Path file = entry.getKey();
                boolean fileHit = false;
                VersionType fileType = null;
                String fileDeclaredVersion = "";

                for (String line : entry.getValue()) {
                    boolean matches = namePattern.matcher(line).find()
                            || (artifactPattern != null && artifactPattern.matcher(line).find());
                    if (!matches) continue;

                    String extracted = extractVersion(line, name);
                    boolean pinned = extracted != null
                            && installedVersion != null
                            && !installedVersion.isBlank()
                            && extracted.equals(installedVersion);

                    fileHit = true;
                    fileType = pinned ? VersionType.PINNED : VersionType.FUZZY;
                    fileDeclaredVersion = extracted != null ? extracted : "";
                    break; // first hit per file is enough, performance reasons
                }

                if (!fileHit) continue;

                results.add(buildResult(
                        name,
                        installedVersion,
                        fileType,
                        fileDeclaredVersion,
                        file,
                        projectRoot
                ));
            }
        }

        return results;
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

    private static String extractVersion(String line, String name) {
        var matcher = VERSION_TOKEN.matcher(line);
        while (matcher.find()) {
            String token = matcher.group();
            // Skip if the token is actually part of the name (e.g. "log4j2").
            if (name.contains(token)) continue;
            return token;
        }
        return null;
    }

    private static Pattern isolatedPattern(String token) {
        return Pattern.compile(
                "(?<![" + BOUNDARY + "])" + Pattern.quote(token) + "(?![" + BOUNDARY + "])"
        );
    }

    private DynamicDetectionResult buildResult(
            String name,
            String installedVersion,
            VersionType versionType,
            String declaredVersion,
            Path file,
            Path projectRoot
    ) {
        BuildFileType buildFileType = inferBuildFileType(file);
        Language language = inferLanguage(buildFileType);

        Dependency declared = new Dependency(
                language,
                buildFileType,
                name,
                declaredVersion != null ? declaredVersion : "",
                versionType
        );

        String sourceFile = file.getFileName().toString();
        Path relativePath = projectRoot.relativize(file.toAbsolutePath());
        String sourceProject = relativePath.getNameCount() > 0
                ? relativePath.getName(0).toString()
                : projectRoot.getFileName().toString();
        String projectFolder = relativePath.getNameCount() > 2
                ? relativePath.getParent().getFileName().toString()
                : sourceProject;

        return new DynamicDetectionResult(
                declared,
                installedVersion != null ? installedVersion : "N/A",
                versionType,
                sourceFile,
                sourceProject,
                projectFolder
        );
    }

    private DynamicDetectionResult buildPinnedByNameResult(
            String name,
            String installedVersion,
            Path projectRoot
    ) {
        BuildFileType buildFileType = BuildFileType.POM_XML;
        Language language = Language.JAVA;

        Dependency declared = new Dependency(
                language,
                buildFileType,
                name,
                "",
                VersionType.PINNED
        );

        String sourceProject = projectRoot.getFileName() != null
                ? projectRoot.getFileName().toString()
                : "N/A";

        return new DynamicDetectionResult(
                declared,
                installedVersion != null ? installedVersion : "N/A",
                VersionType.PINNED,
                "N/A",
                sourceProject,
                sourceProject
        );
    }

    private static BuildFileType inferBuildFileType(Path file) {
        String name = file.getFileName().toString().toLowerCase();
        if (name.equals("pom.xml")) return BuildFileType.POM_XML;
        if (name.equals("requirements.txt")) return BuildFileType.REQUIREMENTS_TXT;
        if (name.equals("build.gradle")) return BuildFileType.BUILD_GRADLE;
        if (name.equals("package.json")) return BuildFileType.PACKAGE_JSON;
        if (name.endsWith(".csproj")) return BuildFileType.CSPROJ;
        if (name.endsWith(".yml") || name.endsWith(".yaml")) {
            // best-effort YAML classification
            String full = file.toString().replace('\\', '/').toLowerCase();
            if (full.contains("/.github/workflows/")) return BuildFileType.GITHUB_ACTIONS_YML;
            return BuildFileType.GITLAB_CI_YML;
        }
        throw new IllegalStateException(
                "Unsupported build file in LightDynamicDetector: " + file
        );
    }

    private static Language inferLanguage(BuildFileType type) {
        return switch (type) {
            case POM_XML, BUILD_GRADLE -> Language.JAVA;
            case REQUIREMENTS_TXT -> Language.PYTHON;
            case PACKAGE_JSON -> Language.NODE_JS;
            case CSPROJ -> Language.CSHARP;
            case GITLAB_CI_YML, GITHUB_ACTIONS_YML -> Language.YAML;
        };
    }
}
