package staticDetection.detection;

import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

public interface PlatformDetector {

    VersionType detect(Dependency dependency) throws Exception;
}
