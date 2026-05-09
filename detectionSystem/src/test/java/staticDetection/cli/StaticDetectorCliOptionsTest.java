package staticDetection.cli;

import org.junit.jupiter.api.Test;
import staticDetection.cache.CacheMode;
import staticDetection.cache.ClassificationCache;
import staticDetection.cache.JsonFileCache;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class StaticDetectorCliOptionsTest {

    @Test
    void defaultsToLookupModeAndNoExplicitFile() {
        StaticDetectorCliOptions opts = StaticDetectorCliOptions.parse(new String[]{});

        assertEquals(CacheMode.LOOKUP, opts.cacheMode());
        assertNull(opts.cacheFile());
        assertInstanceOf(JsonFileCache.class, opts.cache());
    }

    @Test
    void offModeYieldsNoopCacheAndSkipsFileLoading() {
        StaticDetectorCliOptions opts = StaticDetectorCliOptions.parse(new String[]{"--cache-mode=off"});

        assertEquals(CacheMode.OFF, opts.cacheMode());
        assertSame(ClassificationCache.NOOP, opts.cache());
    }

    @Test
    void recordModeIsParsedFromArgsRegardlessOfCase() {
        StaticDetectorCliOptions opts = StaticDetectorCliOptions.parse(new String[]{"--cache-mode=RECORD"});

        assertEquals(CacheMode.RECORD, opts.cacheMode());
        assertInstanceOf(JsonFileCache.class, opts.cache());
    }

    @Test
    void explicitCacheFileFromArgsWins() {
        Path expected = Path.of("custom-cache.json");

        StaticDetectorCliOptions opts = StaticDetectorCliOptions.parse(
                new String[]{"--cache-mode=lookup", "--cache-file=" + expected});

        assertEquals(expected, opts.cacheFile());
    }

    @Test
    void spaceSeparatedFlagSyntaxIsSupported() {
        StaticDetectorCliOptions opts = StaticDetectorCliOptions.parse(
                new String[]{"--cache-mode", "record"});

        assertEquals(CacheMode.RECORD, opts.cacheMode());
    }
}
