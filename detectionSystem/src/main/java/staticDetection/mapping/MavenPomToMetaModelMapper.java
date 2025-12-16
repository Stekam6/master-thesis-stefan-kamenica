package staticDetection.mapping;

import com.fasterxml.jackson.databind.JsonNode;
import staticDetection.model.*;

import java.util.ArrayList;
import java.util.List;

public class MavenPomToMetaModelMapper {

    public List<Dependency> map(JsonNode root) {

        List<Dependency> result = new ArrayList<>();
        // dependencies
        mapArtifactArray(
                root.path("dependencies").path("dependency"),
                result
        );
        // plugins
        mapArtifactArray(
                root.path("build")
                        .path("plugins")
                        .path("plugin"),
                result
        );
        return result;
    }

    private void mapArtifactArray(JsonNode nodes, List<Dependency> result) {
        if (!nodes.isArray()) {
            return;
        }
        for (JsonNode node : nodes) {
            String groupId = node.has("groupId")
                    ? node.get("groupId").asText()
                    : "org.apache.maven.plugins"; // default for plugins
            String artifactId = node.path("artifactId").asText(null);
            String version = node.has("version")
                    ? node.get("version").asText()
                    : null;

            if (artifactId == null) {
                continue;
            }

            result.add(new Dependency(
                    Language.JAVA,
                    BuildFileType.POM_XML,
                    groupId + ":" + artifactId,
                    version,
                    VersionType.UNKNOWN
            ));
        }
    }
}