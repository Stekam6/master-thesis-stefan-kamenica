package dynamicDetection.detection;

import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

public record DynamicDetectionResult(
        Dependency declaredDependency,
        String installedVersion,
        VersionType versionType,
        String sourceFile,
        String sourceProject,
        String projectFolder
) {}
