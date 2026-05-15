package evaluation;

public enum Classification {
    FUZZY,
    PINNED,
    UNKNOWN;

    public static Classification fromString(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Classification value must not be null");
        }
        String normalized = value.trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Classification value must not be blank");
        }
        try {
            return Classification.valueOf(normalized.toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Unknown classification value: '" + value + "' (allowed: FUZZY, PINNED, UNKNOWN)");
        }
    }
}
