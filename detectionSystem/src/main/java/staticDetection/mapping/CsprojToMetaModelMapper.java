package staticDetection.mapping;

import com.fasterxml.jackson.databind.JsonNode;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.util.ArrayList;
import java.util.List;

public class CsprojToMetaModelMapper {

    public List<Dependency> map(JsonNode root) {
        List<Dependency> result = new ArrayList<>();

        JsonNode itemGroups = root.path("ItemGroup");
        if (itemGroups.isArray()) {
            for (JsonNode group: itemGroups) {
                mapItemGroup(group, result);
            }
        } else {
            mapItemGroup(itemGroups, result);
        }

        return result;
    }

    private void mapItemGroup(JsonNode group, List<Dependency> result) {
        JsonNode refs = group.path("PackageReference");

        if (refs.isArray()) {
            for (JsonNode ref: refs) {
                mapReference(ref,result);
            }
        } else {
            mapReference(refs, result);
        }
    }

    private void mapReference(JsonNode ref, List<Dependency> result){
        if(!ref.isObject()) {
            return;
        }
        String name = ref.path("Include").asText(null);
        String version = ref.has("Version")
                ? ref.get("Version").asText()
                : null;

        if (name == null){
            return;
        }

        result.add(new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                name,
                version,
                VersionType.UNKNOWN
        ));
    }
}
