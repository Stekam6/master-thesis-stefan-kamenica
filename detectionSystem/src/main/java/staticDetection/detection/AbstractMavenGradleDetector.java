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
import java.util.HashSet;
import java.util.Set;

public abstract class AbstractMavenGradleDetector implements PlatformDetector {

    private static final String MAVEN_SEARCH_URL = "https://search.maven.org/solrsearch/select";
    private static final int MAX_VERSIONS = 200; // Take the last 200 rows from API into account --> performance-safety-tradeoff

    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final ObjectMapper objectMapper = new ObjectMapper();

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

        Set<String> loadedVersions = queryLoadedVersions(groupId, artifactId);
        if (loadedVersions.isEmpty()){
            return VersionType.UNKNOWN;
        }

        return classifyVersion(declaredVersion, loadedVersions);

    }

    protected abstract Set<String> queryLoadedVersions(String groupId, String artifactId) throws Exception;

    protected Set<String> queryMavenCentral(String groupId, String artifactId) throws Exception {
        String query = "g:\"" + groupId + "\" AND a:\"" + artifactId + "\"";
        String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8);

        String url = MAVEN_SEARCH_URL
                + "?q=" + encodedQuery
                + "&core=gav" // core=gav --> contains GroupId + ArtifactId + Version (each individual version)
                + "&rows=" + MAX_VERSIONS
                + "&wt=json";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<String> response =
                httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        JsonNode root = objectMapper.readTree(response.body());
        JsonNode docs = root.path("response").path("docs");

        Set<String> versions = new HashSet<>();
        for (JsonNode doc : docs) {
            versions.add(doc.path("v").asText());
        }
        return versions;
    }

    private VersionType classifyVersion(String declaredVersion, Set<String> loadedVersions) {
        int matches = 0;

        for(String version : loadedVersions) {
            if (version.equals(declaredVersion) || version.startsWith(declaredVersion + ".")) {
                matches++;
            }
        }

        if(matches == 0){
            return VersionType.UNKNOWN;
        }

        if(matches == 1){
            return VersionType.PINNED;
        }

        return VersionType.FUZZY;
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
