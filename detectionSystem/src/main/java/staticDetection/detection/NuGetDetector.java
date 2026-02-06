package staticDetection.detection;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

public class NuGetDetector implements PlatformDetector {

    private static final String NUGET_BASE_URL = "https://api.nuget.org/v3-flatcontainer";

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
        // Query 1: Check if exact version exists
        boolean exactMatchExists = queryNuGetForExactVersion(packageName, declaredVersion);

        if (exactMatchExists) {
            return VersionType.PINNED;
        }

        // Query 2: Check if any sub-versions exist (prefix match for FUZZY)
        boolean prefixMatchExists = queryNuGetForPrefixMatch(packageName, declaredVersion);

        if (prefixMatchExists) {
            return VersionType.FUZZY;
        }

        if (unknownLoggingEnabled) {
            System.out.println("[UNKNOWN] Dependency: " + packageName + " | Version: " + declaredVersion + " | Reason: not found in NuGet Registry");
        }
        return VersionType.UNKNOWN;
    }

    private boolean queryNuGetForExactVersion(String packageName, String version) throws Exception {
        // NuGet API requires lowercase package IDs
        String packageIdLower = packageName.toLowerCase();
        String versionLower = version.toLowerCase();
        String url = NUGET_BASE_URL + "/" + packageIdLower + "/" + versionLower + "/" + packageIdLower + ".nuspec";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<String> response =
                httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (debugEnabled) {
            System.out.println("[DEBUG] NuGet API Request (exact): " + url);
            System.out.println("[DEBUG] NuGet API Response Status: " + response.statusCode());
        }

        // 200 = version exists
        return response.statusCode() == 200;
    }

    private boolean queryNuGetForPrefixMatch(String packageName, String declaredVersion) throws Exception {
        // NuGet API requires lowercase package IDs
        String packageIdLower = packageName.toLowerCase();
        String url = NUGET_BASE_URL + "/" + packageIdLower + "/index.json";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<String> response =
                httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (debugEnabled) {
            System.out.println("[DEBUG] NuGet API Request (all versions): " + url);
            System.out.println("[DEBUG] NuGet API Response Status: " + response.statusCode());
        }

        if (response.statusCode() != 200) {
            return false;
        }

        JsonNode root = objectMapper.readTree(response.body());
        JsonNode versions = root.path("versions");

        if (versions.isMissingNode() || !versions.isArray()) {
            return false;
        }

        // Check if any version starts with the declared version prefix
        String prefix = declaredVersion.toLowerCase() + ".";
        for (JsonNode versionNode : versions) {
            String availableVersion = versionNode.asText().toLowerCase();
            if (availableVersion.startsWith(prefix)) {
                if (debugEnabled) {
                    System.out.println("[DEBUG] Found prefix match: " + availableVersion + " for declared: " + declaredVersion);
                }
                return true;
            }
        }

        return false;
    }

    private boolean isLatestKeyword(String version) {
        String versionLower = version.toLowerCase();
        return versionLower.equals("*") || versionLower.equals("latest");
    }

    private boolean isRangeSyntax(String version) {
        return version.startsWith("[")
                || version.startsWith("(")
                || version.startsWith(">=")
                || version.startsWith("<=")
                || version.startsWith(">")
                || version.startsWith("<")
                || version.contains(",")
                || version.contains("*");
    }
}
