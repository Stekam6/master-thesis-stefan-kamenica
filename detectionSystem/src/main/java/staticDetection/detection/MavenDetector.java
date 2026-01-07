package staticDetection.detection;


import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

import java.util.Set;

public class MavenDetector extends AbstractMavenGradleDetector {

    @Override
    public VersionType detect(Dependency dependency) throws Exception {
        return super.detect(dependency);
    }

    protected Set<String> queryLoadedVersions(String groupId, String artifactId) throws Exception {
        return queryMavenCentral(groupId, artifactId);
    }
}
