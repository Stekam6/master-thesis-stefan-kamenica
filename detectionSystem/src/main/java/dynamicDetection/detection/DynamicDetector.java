package dynamicDetection.detection;

import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

import java.util.Map;

public class DynamicDetector {

    public VersionType detect(Dependency declared, Map<String, String> installedVersionsByName) {
        String installedVersion = installedVersionsByName.get(declared.getName());

        if (installedVersion == null) {
            System.err.println("WARNING: " + declared.getName() + " was not found in SBOM Tool.");
            return VersionType.UNKNOWN;
        }

        if (declared.getVersion() == null || declared.getVersion().isEmpty()) {
            return VersionType.UNPINNED;
        }

        if (declared.getVersion().equals(installedVersion)) {
            return VersionType.PINNED;
        }

        return VersionType.FUZZY;
    }
}
