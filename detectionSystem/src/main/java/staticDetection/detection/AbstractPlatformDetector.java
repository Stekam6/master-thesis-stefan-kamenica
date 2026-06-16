package staticDetection.detection;

import com.fasterxml.jackson.databind.ObjectMapper;
import staticDetection.cache.CacheMode;
import staticDetection.cache.ClassificationCache;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

import java.net.http.HttpClient;
import java.util.Optional;

public abstract class AbstractPlatformDetector implements PlatformDetector {

    protected static boolean debugEnabled = false;
    protected static boolean unknownLoggingEnabled = false;

    private static ClassificationCache cache = ClassificationCache.NOOP;
    private static CacheMode cacheMode = CacheMode.OFF;

    //Configures the classification cache used by all Maven/Gradle detectors.
    //Must be invoked before any detection runs
    public static void configureCache(ClassificationCache cache, CacheMode mode) {
        AbstractPlatformDetector.cache = (cache != null) ? cache : ClassificationCache.NOOP;
        AbstractPlatformDetector.cacheMode = (mode != null) ? mode : CacheMode.OFF;
    }

    protected final HttpClient httpClient = HttpClient.newHttpClient();
    protected final ObjectMapper objectMapper = new ObjectMapper();

    public static void setDebugEnabled(boolean enabled) {
        debugEnabled = enabled;
    }

    public static boolean isDebugEnabled() {
        return debugEnabled;
    }

    public static void setUnknownLoggingEnabled(boolean enabled) {
        unknownLoggingEnabled = enabled;
    }

    public static boolean isUnknownLoggingEnabled() {
        return unknownLoggingEnabled;
    }

    @Override
    public final VersionType detect(Dependency dependency) throws Exception {
        String packageName = dependency.getName();
        String declaredVersion = dependency.getVersion();

        // Case 1: No version at all
        if (declaredVersion == null || declaredVersion.isBlank()) {
            return VersionType.UNPINNED;
        }

        // Case 2: Obvious fuzzy syntax - latest keywords
        if (isLatestKeyword(declaredVersion)) {
            return VersionType.LATEST;
        }

        // Case 3: Range syntax
        if (isRangeSyntax(declaredVersion)) {
            return VersionType.RANGE;
        }

        // Case 4: Non-registry version protocols
        if (isNonRegistryVersion(declaredVersion)) {
            return VersionType.UNKNOWN;
        }

        // Case 5: Query API to check if exact version exists (cache-aware)
        return classifyWithCache(packageName, declaredVersion);
    }

    private VersionType classifyWithCache(String packageName, String declaredVersion) throws Exception {
        String registry = getRegistryId();

        switch (cacheMode) {
            case OFF:
                return classifyVersionViaApi(packageName, declaredVersion);
            case LOOKUP: {
                Optional<VersionType> hit = cache.get(registry, packageName, declaredVersion);
                if (hit.isPresent()) return hit.get();
                // Always record lookup misses so the run produces a visible report.
                staticDetection.cache.CacheMissTracker.record(registry, packageName, declaredVersion);
                if (unknownLoggingEnabled) {
                    System.out.println("[CACHE-MISS] " + registry + " " + packageName + "@" + declaredVersion + " -> UNKNOWN (lookup mode)");
                }
                return VersionType.UNKNOWN;
            }
            case RECORD: {
                Optional<VersionType> hit = cache.get(registry, packageName, declaredVersion);
                if (hit.isPresent()) return hit.get();
                VersionType resolved = classifyVersionViaApi(packageName, declaredVersion);
                cache.put(registry, packageName, declaredVersion, resolved);
                return resolved;
            }
            default:
                throw new IllegalStateException("Unhandled cache mode: " + cacheMode);
        }
    }

    protected abstract boolean isLatestKeyword(String version);

    protected abstract boolean isRangeSyntax(String version);

    protected boolean isNonRegistryVersion(String version) {
        return false;
    }

    //Stable identifier of the package registry used as the top-level key in the cache
    protected abstract String getRegistryId();

    protected abstract VersionType classifyVersionViaApi(String packageName, String declaredVersion) throws Exception;
}
