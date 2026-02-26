package staticDetection.model;

public record DetectionResult(Dependency dependency, VersionType versionType, String sourceFile, String sourceProject, String projectFolder) {
}
