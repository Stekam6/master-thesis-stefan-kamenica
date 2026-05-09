package staticDetection.cache;

//lookup: read-only cache. On a miss, return N/A
//record: read-write cache. On a miss, the live API is queried
public enum CacheMode {
    LOOKUP,
    RECORD,
    OFF;

    // Parses mode identifier (if no value, via cli flag/env variable is provided, default to LOOKUP)
    public static CacheMode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return LOOKUP;
        }
        String normalized = raw.trim().toUpperCase();
        try {
            return CacheMode.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Unknown cache mode '" + raw + "'. Expected one of: lookup, record, off.");
        }
    }
}
