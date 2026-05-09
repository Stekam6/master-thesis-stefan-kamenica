package staticDetection.detection;

import com.fasterxml.jackson.databind.JsonNode;
import staticDetection.model.VersionType;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Iterator;


public class NpmDetector extends AbstractPlatformDetector {

    private static final String NPM_REGISTRY_URL = "https://registry.npmjs.org";

    @Override
    protected String getRegistryId() {
        return "npm";
    }

    @Override
    protected VersionType classifyVersionViaApi(String packageName, String declaredVersion) throws Exception {
        // Query 1: Check if exact version exists
        boolean exactMatchExists = queryNpmRegistryForExactVersion(packageName, declaredVersion);

        if (exactMatchExists) {
            return VersionType.PINNED;
        }

        // Query 2: Check if any sub-versions exist (prefix match for FUZZY)
        boolean prefixMatchExists = queryNpmRegistryForPrefixMatch(packageName, declaredVersion);

        if (prefixMatchExists) {
            return VersionType.FUZZY;
        }

        if (unknownLoggingEnabled) {
            System.out.println("[UNKNOWN] Dependency: " + packageName + " | Version: " + declaredVersion + " | Reason: not found in NPM Registry");
        }
        return VersionType.UNKNOWN;
    }

    private boolean queryNpmRegistryForExactVersion(String packageName, String version) throws Exception {
        String url = NPM_REGISTRY_URL + "/" + encodePackageName(packageName) + "/" + version;

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<String> response =
                httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (debugEnabled) {
            System.out.println("[DEBUG] NPM Registry API Request (exact): " + url);
            System.out.println("[DEBUG] NPM Registry API Response Status: " + response.statusCode());
        }

        // 200 = version exists, 404 = version not found
        return response.statusCode() == 200;
    }

    private boolean queryNpmRegistryForPrefixMatch(String packageName, String declaredVersion) throws Exception {
        String url = NPM_REGISTRY_URL + "/" + encodePackageName(packageName);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<String> response =
                httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (debugEnabled) {
            System.out.println("[DEBUG] NPM Registry API Request (all versions): " + url);
            System.out.println("[DEBUG] NPM Registry API Response Status: " + response.statusCode());
        }

        if (response.statusCode() != 200) {
            return false;
        }

        JsonNode root = objectMapper.readTree(response.body());
        JsonNode versions = root.path("versions");

        if (versions.isMissingNode() || !versions.isObject()) {
            return false;
        }

        // Check if any version starts with the declared version prefix
        String prefix = declaredVersion + ".";
        Iterator<String> versionNames = versions.fieldNames();
        while (versionNames.hasNext()) {
            String availableVersion = versionNames.next();
            if (availableVersion.startsWith(prefix)) {
                if (debugEnabled) {
                    System.out.println("[DEBUG] Found prefix match: " + availableVersion + " for declared: " + declaredVersion);
                }
                return true;
            }
        }

        return false;
    }

    private String encodePackageName(String packageName) {
        // Scoped packages like @angular/core need URL encoding: @angular/core -> @angular%2Fcore
        if (packageName.startsWith("@") && packageName.contains("/")) {
            return packageName.replace("/", "%2F");
        }
        return packageName;
    }

    @Override
    protected boolean isNonRegistryVersion(String version) {
        return version.startsWith("workspace:")
                || version.startsWith("file:")
                || version.startsWith("link:")
                || version.startsWith("portal:")
                || version.startsWith("git+")
                || version.startsWith("github:");
    }

    @Override
    protected boolean isLatestKeyword(String version) {
        String versionLower = version.toLowerCase();
        return versionLower.equals("latest")
                || versionLower.equals("*")
                || versionLower.equals("x");
    }

    @Override
    protected boolean isRangeSyntax(String version) {
        return version.startsWith("^")
                || version.startsWith("~")
                || version.startsWith(">=")
                || version.startsWith("<=")
                || version.startsWith(">")
                || version.startsWith("<")
                || version.contains("||")
                || version.contains(" - ")
                || version.contains(",")
                || containsXPlaceholder(version);
    }

    private boolean containsXPlaceholder(String version) {
        if (version.equalsIgnoreCase("x")) {
            return false;
        }
        String versionLower = version.toLowerCase();
        return versionLower.contains(".x")
                || versionLower.matches("\\d+\\.x.*");
    }
}
