package staticDetection.detection;

import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

import java.util.Set;

public class GradleDetector extends AbstractMavenGradleDetector{

    @Override
    public VersionType detect(Dependency dependency) throws Exception {
        return super.detect(dependency);
    }

    protected Set<String> queryLoadedVersions(String groupId, String artifactId) throws Exception {
        if(artifactId != null){
            return queryMavenCentral(groupId, artifactId);
        }
        return queryGradlePlugin(groupId);
    }

    private Set<String> queryGradlePlugin(String groupId) throws Exception {
        // Creating matching artifactId from groupId to have complete Maven coordinates
        String artifactId = groupId + ".gradle.plugin";

        // Query the Gradle Plugin Portal's Maven repository
        return queryMavenCentral(groupId, artifactId);
    }

}
