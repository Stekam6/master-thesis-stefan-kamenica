package staticDetection.detection;
import staticDetection.model.Dependency;
import java.util.List;

public class DependencyIgnoreList {

    private static final List<String> IGNORED_PREFIXES = List.of(
            "org.springframework"
    );

    public static boolean shouldIgnore(Dependency dependency) {
        String name = dependency.getName();
        for (String prefix : IGNORED_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isPinnedByName(String name) {
        if (name == null) return false;
        for (String prefix : IGNORED_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
