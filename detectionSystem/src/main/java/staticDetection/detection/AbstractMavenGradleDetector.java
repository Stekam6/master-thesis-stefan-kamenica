package staticDetection.detection;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import staticDetection.cache.CacheMode;
import staticDetection.cache.ClassificationCache;
import staticDetection.model.Dependency;
import staticDetection.model.VersionType;

import java.util.Optional;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

public abstract class AbstractMavenGradleDetector implements PlatformDetector {

    private static final String MAVEN_SEARCH_URL = "https://search.maven.org/solrsearch/select";
    private static final String MAVEN_CENTRAL_REPO_URL = "https://repo1.maven.org/maven2";
    private static final String GOOGLE_MAVEN_URL = "https://dl.google.com/dl/android/maven2";
    private static final String JITPACK_URL = "https://jitpack.io";
    
    private static boolean debugEnabled = false;
    private static boolean unknownLoggingEnabled = false;

    private static ClassificationCache cache = ClassificationCache.NOOP;
    private static CacheMode cacheMode = CacheMode.OFF;


     //Configures the classification cache used by all Maven/Gradle detectors.
     //Must be invoked before any detection runs
    public static void configureCache(ClassificationCache cache, CacheMode mode) {
        AbstractMavenGradleDetector.cache = (cache != null) ? cache : ClassificationCache.NOOP;
        AbstractMavenGradleDetector.cacheMode = (mode != null) ? mode : CacheMode.OFF;
    }

    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final XmlMapper xmlMapper = new XmlMapper();
    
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
            if (unknownLoggingEnabled) {
                System.out.println("[UNKNOWN] Dependency: " + dependency.getName() + " | Version: " + declaredVersion + " | Reason: invalid format - too many colons");
            }
            return VersionType.UNKNOWN;
        }

        // Case 1: No version at all
        if(declaredVersion == null || declaredVersion.isBlank()) {
            return VersionType.UNPINNED;
        }

        // Case 2: Version contains colon (malformed - likely parsing error from dependency string)
        if(declaredVersion.contains(":")) {
            if (unknownLoggingEnabled) {
                System.out.println("[UNKNOWN] Dependency: " + dependency.getName() + " | Version: " + declaredVersion + " | Reason: invalid version format - contains colon");
            }
            return VersionType.UNKNOWN;
        }

        // Case 3: Obvious fuzzy syntax
        if(isLatestKeyword(declaredVersion)){
            return VersionType.LATEST;
        }

        if(isRangeSyntax(declaredVersion)){
            return VersionType.RANGE;
        }

        // Case 4: Query API to check if exact version exists (cache-aware)
        return classifyWithCache(groupId, artifactId, declaredVersion);
    }

    private VersionType classifyWithCache(String groupId, String artifactId, String declaredVersion) throws Exception {
        String depName = (artifactId == null) ? groupId : groupId + ":" + artifactId;
        String registry = getRegistryId();

        switch (cacheMode) {
            case OFF:
                return classifyVersionViaApi(groupId, artifactId, declaredVersion);
            case LOOKUP: {
                Optional<VersionType> hit = cache.get(registry, depName, declaredVersion);
                if (hit.isPresent()) return hit.get();
                // Always record lookup misses so the run produces a visible report.
                staticDetection.cache.CacheMissTracker.record(registry, depName, declaredVersion);
                if (unknownLoggingEnabled) {
                    System.out.println("[CACHE-MISS] " + registry + " " + depName + "@" + declaredVersion + " -> UNKNOWN (lookup mode)");
                }
                return VersionType.UNKNOWN;
            }
            case RECORD: {
                Optional<VersionType> hit = cache.get(registry, depName, declaredVersion);
                if (hit.isPresent()) return hit.get();
                VersionType resolved = classifyVersionViaApi(groupId, artifactId, declaredVersion);
                cache.put(registry, depName, declaredVersion, resolved);
                return resolved;
            }
            default:
                throw new IllegalStateException("Unhandled cache mode: " + cacheMode);
        }
    }


     //Stable identifier of the package registry used as the top-level key in the cache
    protected abstract String getRegistryId();

    protected abstract VersionType classifyVersionViaApi(String groupId, String artifactId, String declaredVersion) throws Exception;

    protected VersionType queryMavenCentralForVersion(String groupId, String artifactId, String declaredVersion) throws Exception {
        // Query 1: Check if exact version exists
        int exactMatchCount = queryMavenCentral(groupId, artifactId, declaredVersion);

        // If the exact version is found at least once, it is considered pinned.
        if (exactMatchCount >= 1) {
            return VersionType.PINNED;
        }
        
        // Query 2: Check if any sub-versions exist (e.g., "4.1.*" for declared "4.1")
        int wildcardMatchCount = queryMavenCentral(groupId, artifactId, declaredVersion + "*");
        
        if (wildcardMatchCount >= 1) {
            return VersionType.FUZZY;
        }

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

        if (response.statusCode() != 200) {
            if (debugEnabled) {
                System.out.println("[HTTP ERROR] Maven Central API returned non-200 status: " + response.statusCode() + " | Dependency: " + groupId + ":" + artifactId + " | Version: " + version);
            }
            return 0;
        }

        JsonNode root = objectMapper.readTree(response.body());
        return root.path("response").path("numFound").asInt(0);
    }

    protected VersionType queryAllRepositoriesForVersion(String groupId, String artifactId, String declaredVersion) throws Exception {
        VersionType result = queryMavenCentralForVersion(groupId, artifactId, declaredVersion);
        if (result != VersionType.UNKNOWN) {
            return result;
        }

        result = queryMavenCentralRepoForVersion(groupId, artifactId, declaredVersion);
        if (result != VersionType.UNKNOWN) {
            return result;
        }

        result = queryGoogleMavenForVersion(groupId, artifactId, declaredVersion);
        if (result != VersionType.UNKNOWN) {
            return result;
        }

        result = queryJitPackForVersion(groupId, artifactId, declaredVersion);
        if (result != VersionType.UNKNOWN) {
            return result;
        }

        if (unknownLoggingEnabled) {
            System.out.println("[UNKNOWN] Dependency: " + groupId + ":" + artifactId + " | Version: " + declaredVersion + " | Reason: not found in Maven Central (Solr + repo1), Google Maven, JitPack");
        }
        return VersionType.UNKNOWN;
    }

    protected VersionType queryMavenCentralRepoForVersion(String groupId, String artifactId, String declaredVersion) throws Exception {
        if (existsOnRepository(MAVEN_CENTRAL_REPO_URL, groupId, artifactId, declaredVersion)) {
            return VersionType.PINNED;
        }

        if (hasFuzzyMatchOnRepository(MAVEN_CENTRAL_REPO_URL, groupId, artifactId, declaredVersion)) {
            return VersionType.FUZZY;
        }

        return VersionType.UNKNOWN;
    }

    protected VersionType queryGoogleMavenForVersion(String groupId, String artifactId, String declaredVersion) throws Exception {
        if (existsOnRepository(GOOGLE_MAVEN_URL, groupId, artifactId, declaredVersion)) {
            return VersionType.PINNED;
        }

        if (hasFuzzyMatchOnRepository(GOOGLE_MAVEN_URL, groupId, artifactId, declaredVersion)) {
            return VersionType.FUZZY;
        }

        return VersionType.UNKNOWN;
    }

    protected VersionType queryJitPackForVersion(String groupId, String artifactId, String declaredVersion) throws Exception {
        if (existsOnRepository(JITPACK_URL, groupId, artifactId, declaredVersion)) {
            return VersionType.PINNED;
        }

        if (hasFuzzyMatchOnRepository(JITPACK_URL, groupId, artifactId, declaredVersion)) {
            return VersionType.FUZZY;
        }

        return VersionType.UNKNOWN;
    }

    private boolean existsOnRepository(String repoUrl, String groupId, String artifactId, String version) {
        try {
            String groupPath = groupId.replace('.', '/');
            String url = repoUrl
                    + "/" + groupPath
                    + "/" + artifactId
                    + "/" + version
                    + "/" + artifactId + "-" + version + ".pom";

            if (debugEnabled) {
                System.out.println("[DEBUG] Repository artifact check: " + url);
            }

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .GET()
                    .build();

            HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());

            if (debugEnabled) {
                System.out.println("[DEBUG] Repository artifact check status: " + response.statusCode());
            }

            return response.statusCode() == 200;
        } catch (Exception e) {
            if (debugEnabled) {
                System.out.println("[DEBUG] Repository artifact check failed: " + e.getMessage());
            }
            return false;
        }
    }

    private boolean hasFuzzyMatchOnRepository(String repoUrl, String groupId, String artifactId, String declaredVersion) {
        try {
            String groupPath = groupId.replace('.', '/');
            String url = repoUrl
                    + "/" + groupPath
                    + "/" + artifactId
                    + "/maven-metadata.xml";

            if (debugEnabled) {
                System.out.println("[DEBUG] Repository metadata check: " + url);
            }

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                return false;
            }

            JsonNode root = xmlMapper.readTree(response.body());
            JsonNode versions = root.path("versioning").path("versions").path("version");

            String prefix = declaredVersion + ".";
            if (versions.isArray()) {
                for (JsonNode v : versions) {
                    if (v.asText().startsWith(prefix)) {
                        return true;
                    }
                }
            } else if (versions.isTextual()) {
                if (versions.asText().startsWith(prefix)) {
                    return true;
                }
            }

            return false;
        } catch (Exception e) {
            if (debugEnabled) {
                System.out.println("[DEBUG] Repository metadata check failed: " + e.getMessage());
            }
            return false;
        }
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
