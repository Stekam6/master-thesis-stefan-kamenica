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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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


     // Candidate-based heuristic used for every non-pom.xml build file.
     // Direction "build file -> SBOM": instead of projecting every SBOM entry onto
     // the file text, now first extract the dependency candidates that are actually declared in the
     // file and only keep those that resolve to an installed SBOM component.
    private void detectLineBased(
            Path file,
            List<String> lines,
            Map<String, String> installedVersionsByName,
            Path projectRoot,
            List<DynamicDetectionResult> results
    ) {
        BuildFileType buildFileType = BuildFileTypeResolver.inferBuildFileType(file);
        List<DependencyTokenExtractor.Candidate> candidates =
                DependencyTokenExtractor.extract(buildFileType, lines);

        // De-duplicate within a file: the same declared dependency must not yield
        // multiple result rows (e.g. a token appearing on several lines).
        Set<String> emittedNames = new HashSet<>();

        for (DependencyTokenExtractor.Candidate candidate : candidates) {
            String primary = candidate.primaryName();
            if (primary == null || primary.isBlank()) continue;

            // Resolve the candidate against the installed SBOM components.
            // Try the primary key first (e.g. "group:artifact" or npm name), then
            // the optional fallback (e.g. artifactId only) as in detectPomXml.
            String matchedName = null;
            String installedVersion = null;
            if (installedVersionsByName.containsKey(primary)) {
                matchedName = primary;
                installedVersion = installedVersionsByName.get(primary);
            } else if (candidate.fallbackName() != null
                    && installedVersionsByName.containsKey(candidate.fallbackName())) {
                matchedName = candidate.fallbackName();
                installedVersion = installedVersionsByName.get(candidate.fallbackName());
            }

            // No SBOM hit -> the candidate is not an installed dependency: drop it.
            if (matchedName == null) continue;
            if (!emittedNames.add(matchedName)) continue;

            String declaredVersion = candidate.declaredVersion();
            VersionType fileType = classify(matchedName, declaredVersion, installedVersion);
            results.add(buildResult(matchedName, installedVersion, fileType, declaredVersion, file, projectRoot));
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
