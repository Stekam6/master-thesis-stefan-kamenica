package staticDetection.detection;

import java.util.List;

public class PinnedDependencyPrefixes {

    private static final List<String> PINNED_PREFIXES = List.of(
            "org.springframework"
    );

    public static boolean isPinnedByName(String name) {
        if (name == null) return false;
        for (String prefix : PINNED_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
