package staticDetection.detection;

import staticDetection.model.VersionType;

public class MavenDetector extends AbstractMavenGradleDetector {

    @Override
    protected String getRegistryId() {
        return "maven";
    }

    @Override
    protected VersionType classifyVersionViaApi(String groupId, String artifactId, String declaredVersion) throws Exception {
        return queryAllRepositoriesForVersion(groupId, artifactId, declaredVersion);
    }
}
