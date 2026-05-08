package dynamicDetection.lightDetection;

import staticDetection.model.BuildFileType;
import staticDetection.model.Language;

import java.nio.file.Path;

final class BuildFileTypeResolver {

    private BuildFileTypeResolver() {
    }

    static BuildFileType inferBuildFileType(Path file) {
        String name = file.getFileName().toString().toLowerCase();
        if (name.equals("pom.xml")) return BuildFileType.POM_XML;
        if (name.equals("requirements.txt")) return BuildFileType.REQUIREMENTS_TXT;
        if (name.equals("build.gradle")) return BuildFileType.BUILD_GRADLE;
        if (name.equals("package.json")) return BuildFileType.PACKAGE_JSON;
        if (name.endsWith(".csproj")) return BuildFileType.CSPROJ;
        if (name.endsWith(".yml") || name.endsWith(".yaml")) {
            // best-effort YAML classification
            String full = file.toString().replace('\\', '/').toLowerCase();
            if (full.contains("/.github/workflows/")) return BuildFileType.GITHUB_ACTIONS_YML;
            return BuildFileType.GITLAB_CI_YML;
        }
        throw new IllegalStateException(
                "Unsupported build file in LightDynamicDetector: " + file
        );
    }

    static Language inferLanguage(BuildFileType type) {
        return switch (type) {
            case POM_XML, BUILD_GRADLE -> Language.JAVA;
            case REQUIREMENTS_TXT -> Language.PYTHON;
            case PACKAGE_JSON -> Language.NODE_JS;
            case CSPROJ -> Language.CSHARP;
            case GITLAB_CI_YML, GITHUB_ACTIONS_YML -> Language.YAML;
        };
    }
}
