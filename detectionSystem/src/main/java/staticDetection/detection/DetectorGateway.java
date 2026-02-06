package staticDetection.detection;

import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

public class DetectorGateway {

    private final PlatformDetector mavenDetector = new MavenDetector();
    private final PlatformDetector gradleDetector = new GradleDetector();
    private final PlatformDetector pyPiDetector = new PyPiDetector();
    private final PlatformDetector npmDetector = new NpmDetector();
    private final PlatformDetector nuGetDetector = new NuGetDetector();

    public VersionType detect(Dependency dependency) throws Exception {
        BuildFileType buildFileType = dependency.getBuildFileType();

        return switch(buildFileType) {
            case POM_XML -> mavenDetector.detect(dependency);
            case BUILD_GRADLE -> gradleDetector.detect(dependency);
            case REQUIREMENTS_TXT -> pyPiDetector.detect(dependency);
            case PACKAGE_JSON -> npmDetector.detect(dependency);
            case CSPROJ -> nuGetDetector.detect(dependency);
            default -> VersionType.UNKNOWN;
        };
    }
}
