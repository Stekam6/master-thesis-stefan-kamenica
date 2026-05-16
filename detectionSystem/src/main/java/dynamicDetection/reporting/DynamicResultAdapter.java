package dynamicDetection.reporting;

import dynamicDetection.detection.DynamicDetectionResult;
import staticDetection.model.Dependency;
import staticDetection.model.DetectionResult;

import java.util.List;
import java.util.stream.Collectors;

public final class DynamicResultAdapter {

    private DynamicResultAdapter() {
    }

    public static List<DetectionResult> adaptAll(List<DynamicDetectionResult> results) {
        if (results == null || results.isEmpty()) {
            return List.of();
        }
        return results.stream()
                .map(DynamicResultAdapter::toDetectionResult)
                .collect(Collectors.toList());
    }

    public static DetectionResult toDetectionResult(DynamicDetectionResult dynamicResults) {
        Dependency declared = dynamicResults.declaredDependency();
        String version = (dynamicResults.installedVersion() != null && !dynamicResults.installedVersion().isBlank())
                ? dynamicResults.installedVersion()
                : (declared != null ? declared.getVersion() : null);
        Dependency adapted = new Dependency(
                declared != null ? declared.getLanguage() : null,
                declared != null ? declared.getBuildFileType() : null,
                declared != null ? declared.getName() : "<unknown>",
                version,
                dynamicResults.versionType()
        );
        return new DetectionResult(
                adapted,
                dynamicResults.versionType(),
                dynamicResults.sourceFile(),
                dynamicResults.sourceProject(),
                dynamicResults.projectFolder()
        );
    }
}
