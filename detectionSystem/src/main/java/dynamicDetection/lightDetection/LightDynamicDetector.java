package dynamicDetection.lightDetection;

import dynamicDetection.detection.DynamicDetectionResult;
import staticDetection.detection.PinnedDependencyPrefixes;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public class LightDynamicDetector {

    public List<DynamicDetectionResult> detect(
            List<Path> buildFiles,
            Map<String, String> installedVersionsByName,
            String projectPath
    ) throws IOException {

        // Pre-load all build files once: Path -> non-comment lines (heuristic plugin-block filtering applied).
        Map<Path, List<String>> fileLines = BuildFileLineLoader.load(buildFiles);

        Path projectRoot = Path.of(projectPath).toAbsolutePath();
        List<DynamicDetectionResult> results = new ArrayList<>();

        // pom.xml is handled via a Maven-specific block heuristic so that multi-line
        // <dependency>...</dependency> declarations produce exactly one result per
        // declaration with the correct declared version. All other build-file types
        // continue to use the original line-by-line heuristic.
        for (Map.Entry<Path, List<String>> entry : fileLines.entrySet()) {
            Path file = entry.getKey();
            if (isPomXml(file)) {
                detectPomXml(file, entry.getValue(), installedVersionsByName, projectRoot, results);
            } else {
                detectLineBased(file, entry.getValue(), installedVersionsByName, projectRoot, results);
            }
        }

        return results;
    }

    private static boolean isPomXml(Path file) {
        return file.getFileName().toString().equalsIgnoreCase("pom.xml");
    }

    private void detectPomXml(
            Path file,
            List<String> lines,
            Map<String, String> installedVersionsByName,
            Path projectRoot,
            List<DynamicDetectionResult> results
    ) {
        List<MavenDependencyBlockExtractor.Block> blocks = MavenDependencyBlockExtractor.extract(lines);
        for (MavenDependencyBlockExtractor.Block block : blocks) {
            String coordinate = block.coordinate();
            // Try the SBOM-style "group:artifact" key first, then artifactId-only fallback.
            String matchedName = null;
            String installedVersion = null;
            if (installedVersionsByName.containsKey(coordinate)) {
                matchedName = coordinate;
                installedVersion = installedVersionsByName.get(coordinate);
            } else if (installedVersionsByName.containsKey(block.artifactId)) {
                matchedName = block.artifactId;
                installedVersion = installedVersionsByName.get(block.artifactId);
            }
            if (matchedName == null) continue;

            VersionType versionType = classify(matchedName, block.version, installedVersion);
            results.add(buildResult(matchedName, installedVersion, versionType, block.version, file, projectRoot));
        }
    }


     // Original line-based heuristic used for every non-pom.xml build file.
     // Behaviour is unchanged compared to the previous implementation.
    private void detectLineBased(
            Path file,
            List<String> lines,
            Map<String, String> installedVersionsByName,
            Path projectRoot,
            List<DynamicDetectionResult> results
    ) {
        for (Map.Entry<String, String> installed : installedVersionsByName.entrySet()) {
            String name = installed.getKey();
            String installedVersion = installed.getValue();
            if (name == null || name.isBlank()) continue;

            Pattern namePattern = VersionTokenExtractor.isolatedPattern(name);
            int colonIdx = name.indexOf(':');
            Pattern artifactPattern = (colonIdx > 0 && colonIdx < name.length() - 1)
                    ? VersionTokenExtractor.isolatedPattern(name.substring(colonIdx + 1))
                    : null;

            boolean nameFoundInFile = false;
            String fileDeclaredVersion = "";
            for (String line : lines) {
                boolean matches = namePattern.matcher(line).find()
                        || (artifactPattern != null && artifactPattern.matcher(line).find());
                if (!matches) continue;

                nameFoundInFile = true;
                String extracted = VersionTokenExtractor.extractVersion(line, name);
                if (extracted != null && fileDeclaredVersion.isEmpty()) {
                    fileDeclaredVersion = extracted;
                }
            }

            if (!nameFoundInFile) continue;

            VersionType fileType = classify(name, fileDeclaredVersion, installedVersion);
            results.add(buildResult(name, installedVersion, fileType, fileDeclaredVersion, file, projectRoot));
        }
    }

    private VersionType classify(String name, String declaredVersion, String installedVersion) {
        if (PinnedDependencyPrefixes.isPinnedByName(name)) {
            return VersionType.PINNED;
        }
        if (declaredVersion == null || declaredVersion.isBlank()) {
            return VersionType.UNPINNED;
        }
        boolean pinned = installedVersion != null
                && !installedVersion.isBlank()
                && declaredVersion.equals(installedVersion);
        return pinned ? VersionType.PINNED : VersionType.FUZZY;
    }

    private DynamicDetectionResult buildResult(
            String name,
            String installedVersion,
            VersionType versionType,
            String declaredVersion,
            Path file,
            Path projectRoot
    ) {
        BuildFileType buildFileType = BuildFileTypeResolver.inferBuildFileType(file);
        Language language = BuildFileTypeResolver.inferLanguage(buildFileType);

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
}
