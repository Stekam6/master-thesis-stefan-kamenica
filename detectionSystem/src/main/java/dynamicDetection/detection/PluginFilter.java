package dynamicDetection.detection;

import staticDetection.model.Dependency;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

public class PluginFilter {

    private final PluginCoordinateExtractor extractor;
    private Set<String> pluginKeys = Set.of();
    private boolean initialized = false;

    public PluginFilter() {
        this(new PluginCoordinateExtractor());
    }

    public PluginFilter(PluginCoordinateExtractor extractor) {
        this.extractor = extractor;
    }

    public void initialize(List<Path> buildFiles) {
        this.pluginKeys = extractor.extract(buildFiles);
        this.initialized = true;
    }

    public boolean isPlugin(Dependency dep) {
        if (!initialized) {
            throw new IllegalStateException(
                    "PluginFilter.initialize(buildFiles) must be called before isPlugin(...)");
        }
        if (dep == null || dep.getName() == null) {
            return false;
        }
        String key = PluginCoordinateExtractor.normalize(dep.getName());
        if (pluginKeys.contains(key)) {
            return true;
        }
        // Fallback: the static parsers default the Maven plugin group to
        // "org.apache.maven.plugins" only when groupId is present in the XML.
        // For artifactId-only references additionally test the bare artifact id.
        for (String pluginKey : pluginKeys) {
            int colon = pluginKey.indexOf(':');
            if (colon > 0) {
                String artifact = pluginKey.substring(colon + 1);
                if (artifact.equals(key)) {
                    return true;
                }
            }
        }
        return false;
    }

    public Set<String> getPluginKeys() {
        return pluginKeys;
    }
}
