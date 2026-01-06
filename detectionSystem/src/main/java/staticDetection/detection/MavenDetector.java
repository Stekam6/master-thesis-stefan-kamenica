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

public class MavenDetector implements PlatformDetector{

    private static final String MAVEN_SEARCH_URL = "https://search.maven.org/solrsearch/select";
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public VersionType detect(Dependency dependency) throws Exception {
        //String declaredVersion = dependency.getVersion();
        String[] coords = dependency.getName().split(":");
        if (coords.length != 2) {
            return VersionType.UNKNOWN;
        }

        String groupId = coords[0];
        String artifactId = coords[1];

        JsonNode response = queryMavenCentral(groupId, artifactId);
        System.out.println(response);
        return VersionType.LATEST;

    }

    private JsonNode queryMavenCentral(String groupId, String artifactId) throws Exception {

        String query = "g:\"" + groupId + "\" AND a:\"" + artifactId + "\"";
        String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8);

        String url = MAVEN_SEARCH_URL
                + "?q=" + encodedQuery
                + "&rows=1&wt=json";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<String> response =
                httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        return objectMapper.readTree(response.body());
    }
}
