package staticDetection.cache;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import staticDetection.detection.AbstractPlatformDetector;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CacheModeBehaviourTest {

    private static final class SpyDetector extends AbstractPlatformDetector {
        final AtomicInteger apiCalls = new AtomicInteger();
        VersionType apiResult = VersionType.PINNED;

        @Override protected boolean isLatestKeyword(String version) { return false; }
        @Override protected boolean isRangeSyntax(String version) { return false; }
        @Override protected String getRegistryId() { return "test-registry"; }

        @Override
        protected VersionType classifyVersionViaApi(String packageName, String declaredVersion) {
            apiCalls.incrementAndGet();
            return apiResult;
        }
    }

    private static Dependency dep(String name, String version) {
        return new Dependency(Language.JAVA, BuildFileType.POM_XML, name, version, null);
    }

    @AfterEach
    void resetGlobalState() {
        // Restore safe defaults so tests do not bleed into each other.
        AbstractPlatformDetector.configureCache(ClassificationCache.NOOP, CacheMode.OFF);
    }

    @Test
    void offModeAlwaysCallsApi() throws Exception {
        SpyDetector detector = new SpyDetector();
        AbstractPlatformDetector.configureCache(ClassificationCache.NOOP, CacheMode.OFF);

        assertEquals(VersionType.PINNED, detector.detect(dep("foo", "1.0.0")));
        assertEquals(VersionType.PINNED, detector.detect(dep("foo", "1.0.0")));
        assertEquals(2, detector.apiCalls.get(), "OFF mode must always hit the API");
    }

    @Test
    void lookupModeNeverCallsApiAndReturnsUnknownOnMiss(@TempDir Path tmp) throws Exception {
        SpyDetector detector = new SpyDetector();
        JsonFileCache cache = new JsonFileCache(tmp.resolve("cache.json"));
        cache.put("test-registry", "known", "1.0.0", VersionType.PINNED);
        AbstractPlatformDetector.configureCache(cache, CacheMode.LOOKUP);

        assertEquals(VersionType.PINNED, detector.detect(dep("known", "1.0.0")), "cache hit");
        assertEquals(VersionType.UNKNOWN, detector.detect(dep("unknown", "9.9.9")), "miss → UNKNOWN");
        assertEquals(0, detector.apiCalls.get(), "LOOKUP must never hit the API");
    }

    @Test
    void recordModeCallsApiOnMissAndPersistsResult(@TempDir Path tmp) throws Exception {
        Path cacheFile = tmp.resolve("cache.json");
        SpyDetector detector = new SpyDetector();
        JsonFileCache cache = new JsonFileCache(cacheFile);
        AbstractPlatformDetector.configureCache(cache, CacheMode.RECORD);

        // First call → miss → API; second call → hit → no API.
        assertEquals(VersionType.PINNED, detector.detect(dep("freshDep", "2.0.0")));
        assertEquals(VersionType.PINNED, detector.detect(dep("freshDep", "2.0.0")));
        assertEquals(1, detector.apiCalls.get(), "RECORD must call the API exactly once per (name,version)");

        cache.flush();
        assertTrue(Files.exists(cacheFile), "RECORD must persist the cache to disk on flush");

        // Reload from disk and verify the recorded entry survived.
        JsonFileCache reloaded = new JsonFileCache(cacheFile);
        assertEquals(VersionType.PINNED,
                reloaded.get("test-registry", "freshDep", "2.0.0").orElseThrow());
    }
}
