package staticDetection.mapping;
import staticDetection.model.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class BuildGradleToMetaModelMapper {

    public List<Dependency> map(List<String> lines) {
        Map<String, String> properties = new HashMap<>();
        List<Dependency> result = new ArrayList<>();

        extractProperties(lines, properties);
        extractPlugins(lines, result);
        extractDependencies(lines, result, properties);

        return result;
    }

    private void extractProperties(List<String> lines, Map<String, String> properties) {
        boolean inExtBlock = false;
        Pattern propertyPattern = Pattern.compile("(\\w+)\\s*=\\s*['\"]([^'\"]+)['\"]");

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("ext {")) {
                inExtBlock = true;
                continue;
            }
            if (inExtBlock && trimmed.equals("}")) {
                inExtBlock = false;
                continue;
            }

            if (inExtBlock) {
                if (trimmed.startsWith("//")) continue;
                Matcher matcher = propertyPattern.matcher(trimmed);
                if (matcher.find()) {
                    properties.put(matcher.group(1), matcher.group(2));
                }
            }
        }
    }

    private void extractPlugins(List<String> lines, List<Dependency> result) {
        boolean inPluginsBlock = false;
        Pattern pluginPattern = Pattern.compile("id\\s+['\"]([^'\"]+)['\"](?:\\s+version\\s+['\"]([^'\"]+)['\"])?");

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("plugins {")) {
                inPluginsBlock = true;
                continue;
            }
            if (inPluginsBlock && trimmed.equals("}")) {
                inPluginsBlock = false;
                continue;
            }

            if (inPluginsBlock) {
                if (trimmed.startsWith("//")) continue;
                Matcher matcher = pluginPattern.matcher(trimmed);
                if (matcher.find()) {
                    String id = matcher.group(1);
                    String version = matcher.group(2);
                    result.add(new Dependency(
                            Language.JAVA,
                            BuildFileType.BUILD_GRADLE,
                            id,
                            version,
                            VersionType.UNKNOWN
                    ));
                }
            }
        }
    }

    private void extractDependencies(List<String> lines, List<Dependency> result, Map<String, String> properties) {
        boolean inDependenciesBlock = false;
        // This pattern matches various dependency configurations and captures the full string inside quotes
        Pattern depPattern = Pattern.compile("(?:implementation|kapt|classpath|androidTestImplementation|coreLibraryDesugaring|testImplementation|testRuntimeOnly|api|runtimeOnly|compileOnly)\\s+(?:platform\\()?\\s*['\"]([^'\"]+)['\"]\\s*\\)?");

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("dependencies {")) {
                inDependenciesBlock = true;
                continue;
            }
            if (inDependenciesBlock && trimmed.equals("}")) {
                inDependenciesBlock = false;
                continue;
            }

            if (inDependenciesBlock) {
                if (trimmed.startsWith("//")) continue;
                Matcher matcher = depPattern.matcher(trimmed);
                if (matcher.find()) {
                    String depString = matcher.group(1);
                    processDependencyString(depString, result, properties);
                }
            }
        }
    }

    private void processDependencyString(String depString, List<Dependency> result, Map<String, String> properties) {
        // Resolve properties like ${slf4jVersion}
        String resolved = resolveProperties(depString, properties);

        String name;
        String version = null;

        if (resolved.contains(":")) {
            String[] parts = resolved.split(":", 3);
            if (parts.length >= 2) {
                name = parts[0] + ":" + parts[1];
                if (parts.length >= 3) {
                    version = parts[2];
                }
            } else {
                name = resolved;
            }
        } else {
            name = resolved;
        }

        result.add(new Dependency(
                Language.JAVA,
                BuildFileType.BUILD_GRADLE,
                name,
                version,
                VersionType.UNKNOWN
        ));
    }

    private String resolveProperties(String input, Map<String, String> properties) {
        String result = input;
        for (Map.Entry<String, String> entry : properties.entrySet()) {
            String placeholder = "${" + entry.getKey() + "}";
            if (result.contains(placeholder)) {
                result = result.replace(placeholder, entry.getValue());
            }
            // Also handle without braces if any
            String simplePlaceholder = "$" + entry.getKey();
            if (result.contains(simplePlaceholder)) {
                result = result.replace(simplePlaceholder, entry.getValue());
            }
        }
        return result;
    }
}
