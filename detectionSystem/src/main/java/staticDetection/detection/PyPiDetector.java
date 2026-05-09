package staticDetection.detection;

import com.fasterxml.jackson.databind.JsonNode;
import staticDetection.model.VersionType;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Iterator;


public class PyPiDetector extends AbstractPlatformDetector {

    @Override
    protected String getRegistryId() {
        return "pypi";
    }

    private static final String PYPI_BASE_URL = "https://pypi.org/pypi";

    @Override
    protected VersionType classifyVersionViaApi(String packageName, String declaredVersion) throws Exception {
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

        if (unknownLoggingEnabled) {
            System.out.println("[UNKNOWN] Dependency: " + packageName + " | Version: " + declaredVersion + " | Reason: version not found in PyPI");
        }
        return VersionType.UNKNOWN;
    }

    @Override
    protected boolean isLatestKeyword(String version) {
        String versionToLowerCase = version.toLowerCase();
        return versionToLowerCase.equals("latest") || versionToLowerCase.equals("*");
    }

    @Override
    protected boolean isRangeSyntax(String version) {
        return version.startsWith(">=")
                || version.startsWith("<=")
                || version.startsWith(">")
                || version.startsWith("<")
                || version.startsWith("~=")
                || version.startsWith("!=")
                || version.contains(",");
    }
}
