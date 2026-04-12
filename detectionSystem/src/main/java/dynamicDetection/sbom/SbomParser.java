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
            String version = component.path("version").asText(null);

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
        return name;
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
