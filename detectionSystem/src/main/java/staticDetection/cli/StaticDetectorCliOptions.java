package staticDetection.cli;

import staticDetection.cache.CacheMode;
import staticDetection.cache.ClassificationCache;
import staticDetection.cache.JsonFileCache;

import java.nio.file.Path;

public final class StaticDetectorCliOptions {

    private final CacheMode cacheMode;
    private final Path cacheFile;
    private final ClassificationCache cache;
    private final boolean verbose;

    private StaticDetectorCliOptions(CacheMode cacheMode, Path cacheFile, ClassificationCache cache, boolean verbose) {
        this.cacheMode = cacheMode;
        this.cacheFile = cacheFile;
        this.cache = cache;
        this.verbose = verbose;
    }

    public static StaticDetectorCliOptions parse(String[] args) {
        CacheMode mode = resolveCacheMode(args);
        Path file = resolveCacheFile(args);
        ClassificationCache cache = (mode == CacheMode.OFF)
                ? ClassificationCache.NOOP
                : new JsonFileCache(file);
        boolean verbose = resolveVerbose(args);
        return new StaticDetectorCliOptions(mode, file, cache, verbose);
    }

    public boolean verbose() {
        return verbose;
    }

    private static boolean resolveVerbose(String[] args) {
        if (args == null) return false;
        for (String a : args) {
            if (a == null) continue;
            if (a.equals("--verbose") || a.equals("-v")) {
                return true;
            }
        }
        return false;
    }

    public CacheMode cacheMode() {
        return cacheMode;
    }

    public Path cacheFile() {
        return cacheFile;
    }

    public ClassificationCache cache() {
        return cache;
    }

    private static CacheMode resolveCacheMode(String[] args) {
        String fromArgs = readArg(args, "--cache-mode");
        if (fromArgs != null) return CacheMode.parse(fromArgs);
        return CacheMode.parse(System.getenv("CACHE_MODE"));
    }

    private static Path resolveCacheFile(String[] args) {
        String fromArgs = readArg(args, "--cache-file");
        if (fromArgs != null && !fromArgs.isBlank()) return Path.of(fromArgs);
        String fromEnv = System.getenv("CACHE_FILE");
        if (fromEnv != null && !fromEnv.isBlank()) return Path.of(fromEnv);
        return null;
    }

    private static String readArg(String[] args, String flag) {
        if (args == null) return null;
        String prefix = flag + "=";
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (a == null) continue;
            if (a.startsWith(prefix)) {
                return a.substring(prefix.length());
            }
            if (a.equals(flag) && i + 1 < args.length) {
                return args[i + 1];
            }
        }
        return null;
    }
}
