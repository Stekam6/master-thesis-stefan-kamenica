package dynamicDetection.detection;

import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;

public class PythonNameNormalizer {

    public static String normalize(Dependency dependency) {
        String name = dependency.getName();
        if (dependency.getBuildFileType() != BuildFileType.REQUIREMENTS_TXT) {
            return name;
        }
        return name.replaceAll("\\[.*?]", "")
                .toLowerCase()
                .replaceAll("[-_.]+", "-");
    }
}
