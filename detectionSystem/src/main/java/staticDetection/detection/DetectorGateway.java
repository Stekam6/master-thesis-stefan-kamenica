package staticDetection.detection;

import dynamicDetection.detection.PluginFilter;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

public class DetectorGateway {

    private final PlatformDetector mavenDetector = new MavenDetector();
    private final PlatformDetector gradleDetector = new GradleDetector();
    private final PlatformDetector pyPiDetector = new PyPiDetector();
    private final PlatformDetector npmDetector = new NpmDetector();
    private final PlatformDetector nuGetDetector = new NuGetDetector();
    private final PluginFilter pluginFilter;

    public DetectorGateway() {
        this(null);
    }

    public DetectorGateway(PluginFilter pluginFilter) {
        this.pluginFilter = pluginFilter;
    }

    public VersionType detect(Dependency dependency) throws Exception {
        if (PinnedDependencyPrefixes.isPinnedByName(dependency.getName())) {
            return VersionType.PINNED;
        }
        if (pluginFilter != null && pluginFilter.isPlugin(dependency)) {
            return null;
        }

        BuildFileType buildFileType = dependency.getBuildFileType();

        return switch(buildFileType) {
            case POM_XML -> mavenDetector.detect(dependency);
            case BUILD_GRADLE -> gradleDetector.detect(dependency);
            case REQUIREMENTS_TXT -> pyPiDetector.detect(dependency);
            case PACKAGE_JSON -> npmDetector.detect(dependency);
            case CSPROJ -> nuGetDetector.detect(dependency);
            case GITLAB_CI_YML, GITHUB_ACTIONS_YML -> detectCiCdDependency(dependency);
            default -> VersionType.UNKNOWN;
        };
    }

    private VersionType detectCiCdDependency(Dependency dependency) throws Exception {
        Language language = dependency.getLanguage();

        return switch(language) {
            case PYTHON -> pyPiDetector.detect(dependency);
            case NODE_JS -> npmDetector.detect(dependency);
            case CSHARP -> nuGetDetector.detect(dependency);
            case JAVA -> mavenDetector.detect(dependency);
            default -> VersionType.UNKNOWN;
        };
    }
}
