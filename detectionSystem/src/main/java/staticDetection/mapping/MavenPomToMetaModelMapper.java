package staticDetection.mapping;

import com.fasterxml.jackson.databind.JsonNode;
import staticDetection.model.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public class MavenPomToMetaModelMapper {

    public List<Dependency> map(JsonNode root) {
        Map<String,String> properties = new HashMap<>();
        List<Dependency> result = new ArrayList<>();

        mapProperties(root, properties);
        resolvePlaceholdersInProperties(properties);

        collectAllDependencies(root, result);
        collectAllPlugins(root, result);

        // profiles
        forEachNode(root.path("profiles").path("profile"), profile -> {
            collectAllDependencies(profile, result);
            collectAllPlugins(profile, result);
        });

        resolvePlaceholders(result, properties);
        return result;
    }

    private void collectAllDependencies(JsonNode node, List<Dependency> result) {
        mapArtifactArray(
                node.path("dependencies").path("dependency"),
                result
        );
        mapArtifactArray(
                node.path("dependencyManagement")
                        .path("dependencies")
                        .path("dependency"),
                result
        );
    }

    private void collectAllPlugins(JsonNode node, List<Dependency> result) {
        JsonNode build = node.path("build");
        mapArtifactArray(build.path("plugins").path("plugin"), result);
        mapArtifactArray(build.path("pluginManagement").path("plugins").path("plugin"), result);
        mapArtifactArray(node.path("reporting").path("plugins").path("plugin"), result);
    }

    private void forEachNode(JsonNode nodes, Consumer<JsonNode> action) {
        if (nodes == null || nodes.isMissingNode()) {
            return;
        }
        if (nodes.isArray()) {
            for (JsonNode node : nodes) {
                action.accept(node);
            }
            return;
        }
        if (nodes.isObject()) {
            action.accept(nodes);
        }
    }

    private void resolvePlaceholdersInProperties(Map<String, String> properties) {
        for (var entry : properties.entrySet()) {
            String value = entry.getValue();
            if (value == null || !isPlaceholder(value)) {
                continue;
            }
            String key = extractPlaceholderKey(value);
            entry.setValue(properties.getOrDefault(key, value));
        }
    }

    private boolean isPlaceholder(String value) {
        return value.startsWith("${") && value.endsWith("}");
    }

    private String extractPlaceholderKey(String placeholder) {
        return placeholder.substring(2, placeholder.length() - 1);
    }

    private void resolvePlaceholders(List<Dependency> dependencies, Map<String, String> properties) {
        for (Dependency dependency : dependencies) {
            String version = dependency.getVersion();
            if (version == null || !isPlaceholder(version)) {
                continue;
            }
            String key = extractPlaceholderKey(version);
            dependency.setVersion(properties.getOrDefault(key, version));
        }
    }

    private void mapProperties(JsonNode root, Map<String,String> properties) {
        JsonNode propertiesNode = root.path("properties");
        if (propertiesNode.isObject()) {
            propertiesNode.fields().forEachRemaining(entry -> properties.put(entry.getKey(), entry.getValue().asText()));
        }
    }

    private void mapArtifactArray(JsonNode nodes, List<Dependency> result) {

        if (nodes == null || nodes.isMissingNode()) {
            return;
        }
        //Multiple entries -> Jackson created an array
        if (nodes.isArray()) {
            for (JsonNode node : nodes) {
                mapSingleArtifact(node, result);
            }
            return;
        }
        //Single entry -> Jackson created an object
        if (nodes.isObject()) {
            mapSingleArtifact(nodes, result);
        }
    }

    private void mapSingleArtifact(JsonNode node, List<Dependency> result) {

        String groupId = node.has("groupId")
                ? node.get("groupId").asText()
                : "org.apache.maven.plugins"; // default for plugins

        String artifactId = node.path("artifactId").asText(null);
        String version = node.has("version")
                ? node.get("version").asText()
                : null;

        if (artifactId == null) {
            return;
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