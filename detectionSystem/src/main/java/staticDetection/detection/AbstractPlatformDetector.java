package staticDetection.detection;

import com.fasterxml.jackson.databind.ObjectMapper;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

import java.net.http.HttpClient;

public abstract class AbstractPlatformDetector implements PlatformDetector {

    protected static boolean debugEnabled = false;
    protected static boolean unknownLoggingEnabled = false;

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

        // Case 5: Query API to check if exact version exists
        return classifyVersionViaApi(packageName, declaredVersion);
    }

    protected abstract boolean isLatestKeyword(String version);

    protected abstract boolean isRangeSyntax(String version);

    protected boolean isNonRegistryVersion(String version) {
        return false;
    }

    protected abstract VersionType classifyVersionViaApi(String packageName, String declaredVersion) throws Exception;
}
