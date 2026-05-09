package staticDetection.cache;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import staticDetection.model.VersionType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class JsonFileCacheTest {

    @Test
    void missReturnsEmpty(@TempDir Path tmp) {
        JsonFileCache cache = new JsonFileCache(tmp.resolve("cache.json"));
        assertTrue(cache.get("maven", "x:y", "1.0").isEmpty());
    }

    @Test
    void putAndGetRoundtrip(@TempDir Path tmp) {
        JsonFileCache cache = new JsonFileCache(tmp.resolve("cache.json"));
        cache.put("maven", "org.foo:bar", "1.2.3", VersionType.PINNED);
        Optional<VersionType> hit = cache.get("maven", "org.foo:bar", "1.2.3");
        assertTrue(hit.isPresent());
        assertEquals(VersionType.PINNED, hit.get());
    }

    @Test
    void flushPersistsEntriesAndIsReadableByNewInstance(@TempDir Path tmp) throws Exception {
        Path file = tmp.resolve("cache.json");

        JsonFileCache writer = new JsonFileCache(file);
        writer.put("npm", "lodash", "4.17.21", VersionType.PINNED);
        writer.put("npm", "lodash", "^4.0.0", VersionType.RANGE);
        writer.put("pypi", "requests", "2.31.0", VersionType.PINNED);
        writer.flush();

        assertTrue(Files.exists(file), "cache file should be created");
        String json = Files.readString(file);
        assertTrue(json.contains("\"npm\""));
        assertTrue(json.contains("\"lodash\""));
        assertTrue(json.contains("\"PINNED\""));

        JsonFileCache reader = new JsonFileCache(file);
        assertEquals(VersionType.PINNED, reader.get("npm", "lodash", "4.17.21").orElseThrow());
        assertEquals(VersionType.RANGE, reader.get("npm", "lodash", "^4.0.0").orElseThrow());
        assertEquals(VersionType.PINNED, reader.get("pypi", "requests", "2.31.0").orElseThrow());
    }

    @Test
    void flushIsNoopWhenNothingChanged(@TempDir Path tmp) {
        Path file = tmp.resolve("cache.json");
        JsonFileCache cache = new JsonFileCache(file);
        cache.flush();
        assertFalse(Files.exists(file), "flush without puts must not create the file");
    }
}
