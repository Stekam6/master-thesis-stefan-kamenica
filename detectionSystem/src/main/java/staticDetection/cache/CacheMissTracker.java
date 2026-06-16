package staticDetection.cache;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Tracks cache misses that occur while running the static detector in
 * CacheMode=LOOKUP mode. A miss means the cache does not contain a
 * classification for a declared dependency version, so the detector is forced
 * to return ("N/A") even though a network lookup could
 * potentially classify it. This is a strong signal that the cache file needs
 * to be refreshed.
 */
public final class CacheMissTracker {

    public record Miss(String registry, String dependency, String version) {
        @Override
        public String toString() {
            return registry + " " + dependency + "@" + version;
        }
    }

    // All misses recorded during the whole run (for the final summary).
    private static final List<Miss> ALL = new ArrayList<>();
    // Misses recorded since the last drain (for per-project output).
    private static final List<Miss> PENDING = new ArrayList<>();

    private CacheMissTracker() {}

    public static synchronized void record(String registry, String dependency, String version) {
        Miss m = new Miss(registry, dependency, version);
        ALL.add(m);
        PENDING.add(m);
    }

    // Returns and clears the misses recorded since the last drain.
    public static synchronized List<Miss> drainPending() {
        if (PENDING.isEmpty()) {
            return Collections.emptyList();
        }
        List<Miss> copy = new ArrayList<>(PENDING);
        PENDING.clear();
        return copy;
    }

    // Returns an immutable snapshot of all misses recorded during the run.
    public static synchronized List<Miss> snapshotAll() {
        return List.copyOf(ALL);
    }

    public static synchronized int totalCount() {
        return ALL.size();
    }

    public static synchronized void reset() {
        ALL.clear();
        PENDING.clear();
    }

    /**
     * Prints the final aggregated cache-miss report grouped per project.
     * Intended to be called at the end of a LOOKUP-mode run so a stale cache
     * is loudly visible in the console tail. No-op semantics for an empty
     * map are preserved: a "cache is up-to-date" line is emitted.
     */
    public static void printReport(Map<String, List<Miss>> missesByProject) {
        int total = missesByProject.values().stream().mapToInt(List::size).sum();
        System.out.println();
        System.out.println("==========================================================");
        if (total == 0) {
            System.out.println("[CACHE LOOKUP REPORT] mode=LOOKUP misses=0  (cache is up-to-date)");
            System.out.println("==========================================================");
            return;
        }
        System.err.println("[CACHE LOOKUP REPORT] mode=LOOKUP misses=" + total);
        System.err.println("----------------------------------------------------------");
        missesByProject.forEach((project, list) -> {
            System.err.println("Project: " + project + "  (" + list.size() + " miss"
                    + (list.size() == 1 ? "" : "es") + ")");
            for (Miss m : list) {
                System.err.println("  - " + m);
            }
        });
        System.err.println("----------------------------------------------------------");
        System.err.println("ACTION REQUIRED: cache returned N/A for the entries above.");
        System.err.println("Re-run with --cache-mode=record to refresh the cache file");
        System.err.println("(cache/dependency-classification-cache.json).");
        System.err.println("==========================================================");
    }
}
