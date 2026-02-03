package staticDetection.detection;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Iterator;

public class PyPiDetector implements PlatformDetector {

    private static final String PYPI_BASE_URL = "https://pypi.org/pypi";

    private static boolean debugEnabled = false;
    private static boolean unknownLoggingEnabled = false;

    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final ObjectMapper objectMapper = new ObjectMapper();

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
    public VersionType detect(Dependency dependency) throws Exception {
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

        // Case 4: Query API to check if exact version exists
        return classifyVersionViaApi(packageName, declaredVersion);
    }

    private VersionType classifyVersionViaApi(String packageName, String declaredVersion) throws Exception {
        String url = PYPI_BASE_URL + "/" + packageName + "/json";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<String> response =
                httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (debugEnabled) {
            System.out.println("[DEBUG] PyPI API Request: " + url);
            System.out.println("[DEBUG] PyPI API Response Status: " + response.statusCode());
        }

        if (response.statusCode() != 200) {
            if (unknownLoggingEnabled) {
                System.out.println("[UNKNOWN] Dependency: " + packageName + " | Version: " + declaredVersion + " | Reason: package not found in PyPI");
            }
            return VersionType.UNKNOWN;
        }

        JsonNode root = objectMapper.readTree(response.body());
        JsonNode releases = root.path("releases");

        if (releases.isMissingNode() || !releases.isObject()) {
            if (unknownLoggingEnabled) {
                System.out.println("[UNKNOWN] Dependency: " + packageName + " | Version: " + declaredVersion + " | Reason: no releases found");
            }
            return VersionType.UNKNOWN;
        }

        // Check if exact version exists
        if (releases.has(declaredVersion)) {
            return VersionType.PINNED;
        }

        // Check if any version starts with the declared version prefix (FUZZY)
        String prefix = declaredVersion + ".";
        Iterator<String> versionNames = releases.fieldNames();
        while (versionNames.hasNext()) {
            String availableVersion = versionNames.next();
            if (availableVersion.startsWith(prefix)) {
                if (debugEnabled) {
                    System.out.println("[DEBUG] Found prefix match: " + availableVersion + " for declared: " + declaredVersion);
                }
                return VersionType.FUZZY;
            }
        }

        // No matches found
        if (unknownLoggingEnabled) {
            System.out.println("[UNKNOWN] Dependency: " + packageName + " | Version: " + declaredVersion + " | Reason: version not found in PyPI");
        }
        return VersionType.UNKNOWN;
    }

    private boolean isLatestKeyword(String version) {
        String versionToLowerCase = version.toLowerCase();
        return versionToLowerCase.equals("latest") || versionToLowerCase.equals("*");
    }

    private boolean isRangeSyntax(String version) {
        return version.startsWith(">=")
                || version.startsWith("<=")
                || version.startsWith(">")
                || version.startsWith("<")
                || version.startsWith("~=")
                || version.startsWith("!=")
                || version.startsWith("===")
                || version.contains(",");
    }
}
