package staticDetection.detection;

import staticDetection.model.VersionType;

public class GradleDetector extends AbstractMavenGradleDetector {

    @Override
    protected VersionType classifyVersionViaApi(String groupId, String artifactId, String declaredVersion) throws Exception {
        if (artifactId != null) {
            return queryMavenCentralForVersion(groupId, artifactId, declaredVersion);
        }
        return queryGradlePluginVersion(groupId, declaredVersion);
    }

    private VersionType queryGradlePluginVersion(String groupId, String declaredVersion) throws Exception {
        // Creating matching artifactId from groupId to have complete Maven coordinates
        String artifactId = groupId + ".gradle.plugin";
        return queryMavenCentralForVersion(groupId, artifactId, declaredVersion);
    }
}
