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

    private Set<String> queryGradlePlugin(String pluginId) throws Exception {
        // Convert plugin ID to Maven coordinates
        String groupId = pluginId;
        String artifactId = pluginId + ".gradle.plugin";

        // Query the Gradle Plugin Portal's Maven repository
        return queryMavenCentral(groupId, artifactId);
    }

}
