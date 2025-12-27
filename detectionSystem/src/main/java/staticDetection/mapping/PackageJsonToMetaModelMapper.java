package staticDetection.mapping;

import com.fasterxml.jackson.databind.JsonNode;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.util.ArrayList;
import java.util.List;

public class PackageJsonToMetaModelMapper {

    public List<Dependency> map(JsonNode root) {
        List<Dependency> result = new ArrayList<>();

        mapDependencySection(root, "dependencies", result);
        mapDependencySection(root, "devDependencies", result);
        mapDependencySection(root, "optionalDependencies", result);
        mapDependencySection(root, "peerDependencies", result);

        return result;
    }

    private void mapDependencySection(JsonNode root, String section, List<Dependency> result) {
        JsonNode deps = root.path(section);
        if(!deps.isObject()){
            return;
        }

        deps.fields().forEachRemaining(entry -> {
            String name = entry.getKey();
            String version = entry.getValue().asText();

            result.add(new Dependency(
                    Language.JAVASCRIPT,
                    BuildFileType.PACKAGE_JSON,
                    name,
                    version,
                    VersionType.UNKNOWN
            ));
        });
    }
}
