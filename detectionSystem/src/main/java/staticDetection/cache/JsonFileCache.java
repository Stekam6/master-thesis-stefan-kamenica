package staticDetection.cache;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import staticDetection.model.VersionType;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class JsonFileCache implements ClassificationCache {

    public static final Path DEFAULT_REPO_PATH =
            Path.of("src", "main", "resources", "cache", "dependency-classification-cache.json");
    public static final String DEFAULT_CLASSPATH_RESOURCE =
            "/cache/dependency-classification-cache.json";

    private final ObjectMapper mapper = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    private final Path explicitPath;
    private final Map<String, Map<String, Map<String, VersionType>>> store = new ConcurrentHashMap<>();
    private volatile boolean dirty = false;

    public JsonFileCache() {
        this(null);
    }


    // @param explicitPath user-supplied cache file path (CLI/ENV); may be null to use the default resolution chain.
    public JsonFileCache(Path explicitPath) {
        this.explicitPath = explicitPath;
        load();
    }

    private void load() {
        try (InputStream in = openLoadStream()) {
            if (in == null) {
                return; // start with an empty cache
            }
            JsonNode root = mapper.readTree(in);
            if (root == null || !root.isObject()) {
                return;
            }
            Iterator<Map.Entry<String, JsonNode>> registries = root.fields();
            while (registries.hasNext()) {
                Map.Entry<String, JsonNode> registryEntry = registries.next();
                JsonNode names = registryEntry.getValue();
                if (!names.isObject()) continue;
                Map<String, Map<String, VersionType>> nameMap = new ConcurrentHashMap<>();
                Iterator<Map.Entry<String, JsonNode>> nameIterator = names.fields();
                while (nameIterator.hasNext()) {
                    Map.Entry<String, JsonNode> nameEntry = nameIterator.next();
                    JsonNode versions = nameEntry.getValue();
                    if (!versions.isObject()) continue;
                    Map<String, VersionType> versionMap = new ConcurrentHashMap<>();
                    Iterator<Map.Entry<String, JsonNode>> versionIterator = versions.fields();
                    while (versionIterator.hasNext()) {
                        Map.Entry<String, JsonNode> verEntry = versionIterator.next();
                        try {
                            versionMap.put(verEntry.getKey(),
                                    VersionType.valueOf(verEntry.getValue().asText()));
                        } catch (IllegalArgumentException ignored) {
                            // skip unrecognized types defensively
                        }
                    }
                    nameMap.put(nameEntry.getKey(), versionMap);
                }
                store.put(registryEntry.getKey(), nameMap);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load classification cache: " + e.getMessage(), e);
        }
    }

    private InputStream openLoadStream() throws IOException {
        if (explicitPath != null && Files.exists(explicitPath)) {
            return Files.newInputStream(explicitPath);
        }
        if (Files.exists(DEFAULT_REPO_PATH)) {
            return Files.newInputStream(DEFAULT_REPO_PATH);
        }
        // Classpath fallback for packaged JAR / Docker
        return JsonFileCache.class.getResourceAsStream(DEFAULT_CLASSPATH_RESOURCE);
    }

    @Override
    public Optional<VersionType> get(String registry, String name, String version) {
        Map<String, Map<String, VersionType>> nameMap = store.get(registry);
        if (nameMap == null) return Optional.empty();
        Map<String, VersionType> versionMap = nameMap.get(name);
        if (versionMap == null) return Optional.empty();
        return Optional.ofNullable(versionMap.get(version));
    }

    @Override
    public void put(String registry, String name, String version, VersionType type) {
        if (type == null) return;
        store.computeIfAbsent(registry, r -> new ConcurrentHashMap<>())
             .computeIfAbsent(name, n -> new ConcurrentHashMap<>())
             .put(version, type);
        dirty = true;
    }

    @Override
    public synchronized void flush() {
        if (!dirty) return;

        Path target = resolveWriteTarget();
        ObjectNode root = mapper.createObjectNode();
        store.forEach((registry, names) -> {
            ObjectNode regNode = root.putObject(registry);
            names.forEach((name, versions) -> {
                ObjectNode nameNode = regNode.putObject(name);
                versions.forEach((version, type) -> nameNode.put(version, type.name()));
            });
        });

        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
            mapper.writeValue(tmp.toFile(), root);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            dirty = false;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to persist classification cache to " + target + ": " + e.getMessage(), e);
        }
    }

    private Path resolveWriteTarget() {
        if (explicitPath != null) return explicitPath;
        return DEFAULT_REPO_PATH;
    }
}
