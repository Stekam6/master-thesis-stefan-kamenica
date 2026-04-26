package dynamicDetection.detection;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PluginCoordinateExtractor {

    private static final String DEFAULT_MAVEN_PLUGIN_GROUP = "org.apache.maven.plugins";

    private static final Pattern GRADLE_PLUGIN_ID_PATTERN =
            Pattern.compile("id\\s+['\"]([^'\"]+)['\"]");

    private static final Pattern GRADLE_CLASSPATH_PATTERN =
            Pattern.compile("classpath\\s+['\"]([^'\"]+)['\"]");

    private final XmlMapper xmlMapper = new XmlMapper();

    public Set<String> extract(List<Path> buildFiles) {
        Set<String> keys = new HashSet<>();
        if (buildFiles == null) {
            return keys;
        }
        for (Path file : buildFiles) {
            String name = file.getFileName().toString().toLowerCase();
            try {
                if (name.equals("pom.xml")) {
                    extractFromMaven(file, keys);
                } else if (name.equals("build.gradle")) {
                    extractFromGradle(file, keys);
                }
            } catch (Exception ex) {
                // Be tolerant: a malformed build file should not break the dynamic pipeline.
                System.err.println("PluginCoordinateExtractor: failed to read " + file + ": " + ex.getMessage());
            }
        }
        return keys;
    }

    private void extractFromMaven(Path file, Set<String> keys) throws Exception {
        JsonNode root = xmlMapper.readTree(Files.readAllBytes(file));
        if (root == null || root.isMissingNode()) {
            return;
        }
        collectMavenPlugins(root, keys);

        // Plugins declared inside <profiles><profile>
        JsonNode profiles = root.path("profiles").path("profile");
        if (profiles.isArray()) {
            for (JsonNode profile : profiles) {
                collectMavenPlugins(profile, keys);
            }
        } else if (profiles.isObject()) {
            collectMavenPlugins(profiles, keys);
        }
    }

    private void collectMavenPlugins(JsonNode node, Set<String> keys) {
        JsonNode build = node.path("build");
        addMavenPluginNodes(build.path("plugins").path("plugin"), keys);
        addMavenPluginNodes(build.path("pluginManagement").path("plugins").path("plugin"), keys);
        addMavenPluginNodes(node.path("reporting").path("plugins").path("plugin"), keys);
    }

    private void addMavenPluginNodes(JsonNode nodes, Set<String> keys) {
        if (nodes == null || nodes.isMissingNode()) {
            return;
        }
        if (nodes.isArray()) {
            for (JsonNode plugin : nodes) {
                addMavenPlugin(plugin, keys);
            }
        } else if (nodes.isObject()) {
            addMavenPlugin(nodes, keys);
        }
    }

    private void addMavenPlugin(JsonNode plugin, Set<String> keys) {
        String groupId = plugin.has("groupId")
                ? plugin.get("groupId").asText()
                : DEFAULT_MAVEN_PLUGIN_GROUP;
        String artifactId = plugin.path("artifactId").asText(null);
        if (artifactId == null || artifactId.isBlank()) {
            return;
        }
        keys.add(normalize(groupId + ":" + artifactId));
    }

    private void extractFromGradle(Path file, Set<String> keys) throws Exception {
        List<String> lines = Files.readAllLines(file);
        boolean inPluginsBlock = false;
        boolean inBuildscriptDeps = false;
        int buildscriptDepth = 0;

        for (String raw : lines) {
            String line = raw.trim();
            if (line.startsWith("//")) continue;

            // plugins
            if (line.startsWith("plugins {")) {
                inPluginsBlock = true;
                continue;
            }
            if (inPluginsBlock && line.equals("}")) {
                inPluginsBlock = false;
                continue;
            }
            if (inPluginsBlock) {
                Matcher match = GRADLE_PLUGIN_ID_PATTERN.matcher(line);
                if (match.find()) {
                    keys.add(normalize(match.group(1)));
                }
                continue;
            }

            // buildscript { dependencies { classpath "g:a:v" } }
            if (line.startsWith("buildscript")) {
                buildscriptDepth = 1;
                continue;
            }
            if (buildscriptDepth > 0) {
                if (line.contains("dependencies {")) {
                    inBuildscriptDeps = true;
                    continue;
                }
                if (inBuildscriptDeps && line.equals("}")) {
                    inBuildscriptDeps = false;
                    buildscriptDepth--;
                    continue;
                }
                if (inBuildscriptDeps) {
                    Matcher m = GRADLE_CLASSPATH_PATTERN.matcher(line);
                    if (m.find()) {
                        String coordinates = m.group(1);
                        String[] parts = coordinates.split(":", 3);
                        if (parts.length >= 2) {
                            keys.add(normalize(parts[0] + ":" + parts[1]));
                        }
                    }
                    continue;
                }
                if (line.equals("}")) {
                    buildscriptDepth--;
                }
            }
        }
    }

    static String normalize(String key) {
        return key == null ? "" : key.trim().toLowerCase();
    }
}
