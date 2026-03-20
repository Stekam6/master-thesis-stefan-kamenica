package staticDetection.parsing;


import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import staticDetection.mapping.MavenPomToMetaModelMapper;
import staticDetection.model.Dependency;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MavenPomParser implements BuildFileParser {

    private final XmlMapper xmlMapper = new XmlMapper();
    private final MavenPomToMetaModelMapper mapper = new MavenPomToMetaModelMapper();

    @Override
    public boolean supports(Path file) {
        return file.getFileName().toString().equalsIgnoreCase("pom.xml");
    }

    @Override
    public List<Dependency> parse(Path file) throws Exception {
        JsonNode root = xmlMapper.readTree(file.toFile());
        List<Dependency> dependencies = mapper.map(root);

        resolveParentVersions(file, root, dependencies);

        return dependencies;
    }

    private void resolveParentVersions(Path childFile, JsonNode childRoot, List<Dependency> dependencies) {
        Path currentFile = childFile;
        JsonNode currentRoot = childRoot;

        while (hasUnresolvedVersions(dependencies)) {
            Path parentPomPath = resolveParentPomPath(currentFile, currentRoot);
            if (parentPomPath == null || !Files.exists(parentPomPath)) {
                return;
            }

            try {
                JsonNode parentRoot = xmlMapper.readTree(parentPomPath.toFile());

                Map<String, String> parentProperties = extractProperties(parentRoot);
                Map<String, String> managedVersions = extractManagedVersions(parentRoot, parentProperties);

                for (Dependency dep : dependencies) {
                    if (dep.getVersion() == null) {
                        String resolved = managedVersions.get(dep.getName());
                        if (resolved != null) {
                            dep.setVersion(resolved);
                        }
                    } else if (isPlaceholder(dep.getVersion())) {
                        String key = dep.getVersion().substring(2, dep.getVersion().length() - 1);
                        String resolved = parentProperties.getOrDefault(key, dep.getVersion());
                        dep.setVersion(resolved);
                    }
                }

                currentFile = parentPomPath;
                currentRoot = parentRoot;
            } catch (Exception e) {
                // Parent POM could not be parsed — leave versions unresolved
                return;
            }
        }
    }

    private boolean hasUnresolvedVersions(List<Dependency> dependencies) {
        return dependencies.stream().anyMatch(d -> d.getVersion() == null || isPlaceholder(d.getVersion()));
    }

    private boolean isPlaceholder(String value) {
        return value != null && value.startsWith("${") && value.endsWith("}");
    }

    private Path resolveParentPomPath(Path childFile, JsonNode childRoot) {
        JsonNode parentNode = childRoot.path("parent");
        if (parentNode.isMissingNode()) {
            return null;
        }

        JsonNode relativePathNode = parentNode.path("relativePath");
        Path childDirectory = childFile.toAbsolutePath().getParent();

        // No relativePath specified — Maven default is ../pom.xml
        if (relativePathNode.isMissingNode()) {
            return childDirectory.resolve("../pom.xml").normalize();
        }

        // Empty <relativePath/> means external parent — skip local resolution
        String relativePath = relativePathNode.asText("").trim();
        if (relativePath.isEmpty()) {
            return null;
        }

        // Explicit relativePath
        Path resolved = childDirectory.resolve(relativePath).normalize();
        if (Files.isDirectory(resolved)) {
            resolved = resolved.resolve("pom.xml");
        }
        return resolved;
    }

    private Map<String, String> extractProperties(JsonNode root) {
        Map<String, String> properties = new HashMap<>();
        JsonNode propertiesNode = root.path("properties");
        if (propertiesNode.isObject()) {
            propertiesNode.fields().forEachRemaining(
                    entry -> properties.put(entry.getKey(), entry.getValue().asText())
            );
        }
        // Resolve property-to-property references
        for (var entry : properties.entrySet()) {
            String value = entry.getValue();
            if (value != null && value.startsWith("${") && value.endsWith("}")) {
                String key = value.substring(2, value.length() - 1);
                entry.setValue(properties.getOrDefault(key, value));
            }
        }
        return properties;
    }

    private Map<String, String> extractManagedVersions(JsonNode root, Map<String, String> properties) {
        Map<String, String> versions = new HashMap<>();
        JsonNode deps = root.path("dependencyManagement").path("dependencies").path("dependency");

        if (deps.isMissingNode()) {
            return versions;
        }

        if (deps.isObject()) {
            addManagedVersion(deps, properties, versions);
        } else if (deps.isArray()) {
            for (JsonNode dep : deps) {
                addManagedVersion(dep, properties, versions);
            }
        }

        return versions;
    }

    private void addManagedVersion(JsonNode dep, Map<String, String> properties, Map<String, String> versions) {
        String groupId = dep.path("groupId").asText(null);
        String artifactId = dep.path("artifactId").asText(null);
        String version = dep.path("version").asText(null);

        if (groupId == null || artifactId == null || version == null) {
            return;
        }

        // Resolve property placeholders in version
        if (version.startsWith("${") && version.endsWith("}")) {
            String key = version.substring(2, version.length() - 1);
            version = properties.getOrDefault(key, version);
        }

        versions.put(groupId + ":" + artifactId, version);
    }
}
