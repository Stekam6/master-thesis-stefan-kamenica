package staticDetection.detection;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import staticDetection.model.VersionType;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

public class GradleDetector extends AbstractMavenGradleDetector {

    private static final String GRADLE_PLUGIN_PORTAL_URL = "https://plugins.gradle.org/m2";

    @Override
    protected String getRegistryId() {
        return "gradle";
    }

    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final XmlMapper xmlMapper = new XmlMapper();

    @Override
    protected VersionType classifyVersionViaApi(String groupId, String artifactId, String declaredVersion) throws Exception {
        if (artifactId != null) {
            return queryAllRepositoriesForVersion(groupId, artifactId, declaredVersion);
        }
        return queryGradlePluginVersion(groupId, declaredVersion);
    }

    private VersionType queryGradlePluginVersion(String pluginId, String declaredVersion) throws Exception {
        // Pattern 1: Plugin marker artifact on Maven Central
        String markerArtifactId = pluginId + ".gradle.plugin";
        VersionType result = queryMavenCentralForVersion(pluginId, markerArtifactId, declaredVersion);
        if (result != VersionType.UNKNOWN) {
            return result;
        }

        // Pattern 2+3: Resolve real coordinates from Gradle Plugin Portal marker POM
        String[] resolved = resolvePluginCoordinatesFromPortal(pluginId, declaredVersion);
        if (resolved != null) {
            // First try Maven Central with the resolved coordinates
            result = queryMavenCentralForVersion(resolved[0], resolved[1], declaredVersion);
            if (result != VersionType.UNKNOWN) {
                return result;
            }

            // Fallback: check if the artifact exists directly on the Gradle Plugin Portal
            if (existsOnGradlePluginPortal(resolved[0], resolved[1], declaredVersion)) {
                return VersionType.PINNED;
            }
        }

        return VersionType.UNKNOWN;
    }

    private boolean existsOnGradlePluginPortal(String groupId, String artifactId, String version) {
        try {
            String groupPath = groupId.replace('.', '/');
            String url = GRADLE_PLUGIN_PORTAL_URL
                    + "/" + groupPath
                    + "/" + artifactId
                    + "/" + version
                    + "/" + artifactId + "-" + version + ".pom";

            if (isDebugEnabled()) {
                System.out.println("[DEBUG] Gradle Plugin Portal artifact check: " + url);
            }

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (isDebugEnabled()) {
                System.out.println("[DEBUG] Gradle Plugin Portal artifact check status: " + response.statusCode());
            }

            return response.statusCode() == 200;
        } catch (Exception e) {
            if (isDebugEnabled()) {
                System.out.println("[DEBUG] Gradle Plugin Portal artifact check failed: " + e.getMessage());
            }
            return false;
        }
    }



    //Fetches the marker POM from the Gradle Plugin Portal and extracts the real groupId and artifactId.
    private String[] resolvePluginCoordinatesFromPortal(String pluginId, String version) {
        try {
            String groupPath = pluginId.replace('.', '/');
            String markerArtifactId = pluginId + ".gradle.plugin";
            String url = GRADLE_PLUGIN_PORTAL_URL
                    + "/" + groupPath
                    + "/" + markerArtifactId
                    + "/" + version
                    + "/" + markerArtifactId + "-" + version + ".pom";

            if (isDebugEnabled()) {
                System.out.println("[DEBUG] Gradle Plugin Portal POM Request: " + url);
            }

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                if (isDebugEnabled()) {
                    System.out.println("[DEBUG] Gradle Plugin Portal returned status: " + response.statusCode());
                }
                return null;
            }

            if (isDebugEnabled()) {
                System.out.println("[DEBUG] Gradle Plugin Portal POM Response: " + response.body());
            }

            JsonNode root = xmlMapper.readTree(response.body());
            JsonNode dependencies = root.path("dependencies").path("dependency");

            // The marker POM contains a single dependency pointing to the real artifact
            JsonNode dep = dependencies.isArray() ? dependencies.get(0) : dependencies;
            if (dep != null && dep.has("groupId") && dep.has("artifactId")) {
                String realGroupId = dep.get("groupId").asText();
                String realArtifactId = dep.get("artifactId").asText();
                return new String[]{realGroupId, realArtifactId};
            }
        } catch (Exception e) {
            if (isDebugEnabled()) {
                System.out.println("[DEBUG] Failed to resolve plugin from Gradle Plugin Portal: " + e.getMessage());
            }
        }
        return null;
    }
}
