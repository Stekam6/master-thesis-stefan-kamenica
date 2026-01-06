package staticDetection.detection;

import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

public class DetectorGateway {

    private final PlatformDetector mavenDetector = new MavenDetector();

    public VersionType detect(Dependency dependency) throws Exception {
        Language language = dependency.getLanguage();

        return switch(language) {
            case JAVA -> mavenDetector.detect(dependency); //MAVEN + Gradle both use Maven Central Package Repository - therefore, one detector is enough.
            default -> VersionType.UNKNOWN;
        };
    }
}
