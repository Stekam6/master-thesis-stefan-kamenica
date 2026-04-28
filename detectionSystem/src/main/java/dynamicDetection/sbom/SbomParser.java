package dynamicDetection.sbom;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class SbomParser {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final Map<String, Language> LANGUAGE_MAP = Map.of(
            "maven", Language.JAVA,
            "pypi", Language.PYTHON,
            "npm", Language.NODE_JS,
            "nuget", Language.CSHARP
    );

    private static final Map<String, BuildFileType> BUILD_FILE_MAP = Map.of(
            "maven", BuildFileType.POM_XML,
            "pypi", BuildFileType.REQUIREMENTS_TXT,
            "npm", BuildFileType.PACKAGE_JSON,
            "nuget", BuildFileType.CSPROJ
    );

    public List<Dependency> parse(String cycloneDxJson) throws IOException {
        List<Dependency> result = new ArrayList<>();
        JsonNode root = objectMapper.readTree(cycloneDxJson);
        JsonNode components = root.path("components");

        if (!components.isArray()) {
            return result;
        }

        for (JsonNode component : components) {
            String purl = component.path("purl").asText(null);
            if (purl == null || purl.isEmpty()) {
                continue;
            }

            String purlType = extractPurlType(purl);
            Language language = LANGUAGE_MAP.get(purlType);
            BuildFileType buildFileType = BUILD_FILE_MAP.get(purlType);

            if (language == null || buildFileType == null) {
                continue;
            }

            String name = buildName(component, language, purl);
            String version = buildVersion(component, language);

            result.add(new Dependency(language, buildFileType, name, version, VersionType.UNKNOWN));
        }

        return result;
    }

    private String extractPurlType(String purl) {
        // purl format: pkg:<type>/...
        if (!purl.startsWith("pkg:")) {
            return null;
        }
        int slashIndex = purl.indexOf('/', 4);
        if (slashIndex == -1) {
            return purl.substring(4);
        }
        return purl.substring(4, slashIndex);
    }

    private String buildName(JsonNode component, Language language, String purl) {
        String name = component.path("name").asText("");
        if (language == Language.JAVA) {
            String group = component.path("group").asText(null);
            if (group != null && !group.isEmpty()) {
                return group + ":" + name;
            }
            // fallback: parse group from purl (pkg:maven/group/artifact@version)
            String groupFromPurl = extractGroupFromPurl(purl);
            if (groupFromPurl != null) {
                return groupFromPurl + ":" + name;
            }
        }
        if (language == Language.CSHARP) {
            String pkgFromPath = extractNugetPackageNameFromProperties(component);
            if (pkgFromPath != null && !pkgFromPath.isEmpty()
                    && (name.isEmpty() || !name.equalsIgnoreCase(pkgFromPath))) {
                return pkgFromPath;
            }
        }
        return name;
    }

    private String buildVersion(JsonNode component, Language language) {
        String version = component.path("version").asText(null);
        if (language == Language.CSHARP) {
            String pathVersion = extractNugetVersionFromProperties(component);
            if (pathVersion != null && !pathVersion.isEmpty()
                    && looksLikeAssemblyStamp(version)) {
                return pathVersion;
            }
        }
        return version;
    }

    private static boolean looksLikeAssemblyStamp(String v) {
        return v != null && v.matches("^\\d+\\.\\d+\\.\\d+\\.\\d+$");
    }

    private String extractNugetVersionFromProperties(JsonNode component) {
        JsonNode props = component.path("properties");
        if (!props.isArray()) {
            return null;
        }
        for (JsonNode p : props) {
            String propName = p.path("name").asText("");
            if (propName.startsWith("syft:location:") && propName.endsWith(":path")) {
                String path = p.path("value").asText("");
                int idx = path.indexOf("/nuget-cache/");
                if (idx >= 0) {
                    String tail = path.substring(idx + "/nuget-cache/".length());
                    int s1 = tail.indexOf('/');
                    if (s1 > 0) {
                        int s2 = tail.indexOf('/', s1 + 1);
                        if (s2 > s1 + 1) {
                            return tail.substring(s1 + 1, s2);
                        }
                    }
                }
            }
        }
        return null;
    }

    private String extractNugetPackageNameFromProperties(JsonNode component) {
        JsonNode props = component.path("properties");
        if (!props.isArray()) {
            return null;
        }
        for (JsonNode p : props) {
            String propName = p.path("name").asText("");
            if (propName.startsWith("syft:location:") && propName.endsWith(":path")) {
                String path = p.path("value").asText("");
                int idx = path.indexOf("/nuget-cache/");
                if (idx >= 0) {
                    String tail = path.substring(idx + "/nuget-cache/".length());
                    int slash = tail.indexOf('/');
                    if (slash > 0) {
                        return tail.substring(0, slash);
                    }
                }
            }
        }
        return null;
    }

    private String extractGroupFromPurl(String purl) {
        // purl format: pkg:maven/group/artifact@version
        int typeEnd = purl.indexOf('/', 4);
        if (typeEnd == -1) {
            return null;
        }
        int groupEnd = purl.indexOf('/', typeEnd + 1);
        if (groupEnd == -1) {
            return null;
        }
        return purl.substring(typeEnd + 1, groupEnd);
    }
}
