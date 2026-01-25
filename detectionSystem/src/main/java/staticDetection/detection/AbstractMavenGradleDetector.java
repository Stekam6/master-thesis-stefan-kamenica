package staticDetection.detection;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

public abstract class AbstractMavenGradleDetector implements PlatformDetector {

    private static final String MAVEN_SEARCH_URL = "https://search.maven.org/solrsearch/select";
    
    private static boolean debugEnabled = false;

    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    public static void setDebugEnabled(boolean enabled) {
        debugEnabled = enabled;
    }
    
    public static boolean isDebugEnabled() {
        return debugEnabled;
    }

    @Override
    public VersionType detect(Dependency dependency) throws Exception {
        String declaredVersion = dependency.getVersion();
        String[] position = dependency.getName().split(":");
        String groupId;
        String artifactId;
        if (position.length == 2) {
            groupId = position[0];
            artifactId = position[1];
        } else if (position.length < 2) {
            groupId = position[0];
            artifactId = null;
        } else {
            return VersionType.UNKNOWN;
        }

        // Case 1: No version at all
        if(declaredVersion == null || declaredVersion.isBlank()) {
            return VersionType.UNPINNED;
        }

        // Case 2: Obvious fuzzy syntax
        if(isLatestKeyword(declaredVersion)){
            return VersionType.LATEST;
        }

        if(isRangeSyntax(declaredVersion)){
            return VersionType.RANGE;
        }

        // Case 3: Query API to check if exact version exists
        return classifyVersionViaApi(groupId, artifactId, declaredVersion);
    }

    protected abstract VersionType classifyVersionViaApi(String groupId, String artifactId, String declaredVersion) throws Exception;

    protected VersionType queryMavenCentralForVersion(String groupId, String artifactId, String declaredVersion) throws Exception {
        // Query 1: Check if exact version exists
        int exactMatchCount = queryMavenCentral(groupId, artifactId, declaredVersion);

        // If the exact version is found at least once, it is considered pinned.
        // Multiple search results can occur due to classifiers (e.g., sources, javadoc)
        // or republished artifacts, but they still represent the same version.
        if (exactMatchCount >= 1) {
            return VersionType.PINNED;
        }
        
        // Query 2: Check if any sub-versions exist (e.g., "4.1.*" for declared "4.1")
        int wildcardMatchCount = queryMavenCentral(groupId, artifactId, declaredVersion + ".*");
        
        if (wildcardMatchCount >= 1) {
            return VersionType.FUZZY;
        }
        // If no sub-versions are found for this prefix, then return UNKNOWN
        return VersionType.UNKNOWN;
    }

    protected int queryMavenCentral(String groupId, String artifactId, String version) throws Exception {
        String query = "g:\"" + groupId + "\" AND a:\"" + artifactId + "\" AND v:" + version;
        String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8);

        String url = MAVEN_SEARCH_URL
                + "?q=" + encodedQuery
                + "&core=gav"
                + "&rows=1"
                + "&wt=json";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<String> response =
                httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (debugEnabled) {
            System.out.println("[DEBUG] Maven Central API Request: " + url);
            System.out.println("[DEBUG] Maven Central API Response: " + response.body());
        }

        JsonNode root = objectMapper.readTree(response.body());
        return root.path("response").path("numFound").asInt(0);
    }

    private boolean isLatestKeyword(String version) {
        String versionToLowerCase = version.toLowerCase();
        return versionToLowerCase.equals("latest") || versionToLowerCase.equals("*") || versionToLowerCase.equals("release");
    }

    private boolean isRangeSyntax(String version) {
        return version.startsWith("[")
                || version.startsWith("(")
                || version.contains(",")
                || version.startsWith(">=")
                || version.startsWith("<=")
                || version.startsWith(">")
                || version.startsWith("<")
                || version.startsWith("^")
                || version.startsWith("~");
    }
}
