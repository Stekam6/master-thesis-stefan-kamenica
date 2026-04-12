package dynamicDetection.sbom;

import org.junit.jupiter.api.Test;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class SbomParserTest {

    private final SbomParser parser = new SbomParser();

    @Test
    void parseMavenComponentWithGroupAndName() throws Exception {
        String json = "{\"bomFormat\":\"CycloneDX\",\"components\":[" +
                "{\"type\":\"library\",\"group\":\"org.bouncycastle\",\"name\":\"bcprov-jdk18on\"," +
                "\"version\":\"1.72\",\"purl\":\"pkg:maven/org.bouncycastle/bcprov-jdk18on@1.72\"}" +
                "]}";

        List<Dependency> result = parser.parse(json);

        assertEquals(1, result.size());
        Dependency dep = result.get(0);
        assertEquals("org.bouncycastle:bcprov-jdk18on", dep.getName());
        assertEquals("1.72", dep.getVersion());
        assertEquals(Language.JAVA, dep.getLanguage());
        assertEquals(BuildFileType.POM_XML, dep.getBuildFileType());
    }

    @Test
    void parsePythonComponent() throws Exception {
        String json = "{\"bomFormat\":\"CycloneDX\",\"components\":[" +
                "{\"type\":\"library\",\"name\":\"requests\"," +
                "\"version\":\"2.31.0\",\"purl\":\"pkg:pypi/requests@2.31.0\"}" +
                "]}";

        List<Dependency> result = parser.parse(json);

        assertEquals(1, result.size());
        Dependency dep = result.get(0);
        assertEquals("requests", dep.getName());
        assertEquals("2.31.0", dep.getVersion());
        assertEquals(Language.PYTHON, dep.getLanguage());
        assertEquals(BuildFileType.REQUIREMENTS_TXT, dep.getBuildFileType());
    }

    @Test
    void parseNpmComponent() throws Exception {
        String json = "{\"bomFormat\":\"CycloneDX\",\"components\":[" +
                "{\"type\":\"library\",\"name\":\"express\"," +
                "\"version\":\"4.18.2\",\"purl\":\"pkg:npm/express@4.18.2\"}" +
                "]}";

        List<Dependency> result = parser.parse(json);

        assertEquals(1, result.size());
        Dependency dep = result.get(0);
        assertEquals("express", dep.getName());
        assertEquals("4.18.2", dep.getVersion());
        assertEquals(Language.NODE_JS, dep.getLanguage());
        assertEquals(BuildFileType.PACKAGE_JSON, dep.getBuildFileType());
    }

    @Test
    void parseNugetComponent() throws Exception {
        String json = "{\"bomFormat\":\"CycloneDX\",\"components\":[" +
                "{\"type\":\"library\",\"name\":\"Newtonsoft.Json\"," +
                "\"version\":\"13.0.3\",\"purl\":\"pkg:nuget/Newtonsoft.Json@13.0.3\"}" +
                "]}";

        List<Dependency> result = parser.parse(json);

        assertEquals(1, result.size());
        Dependency dep = result.get(0);
        assertEquals("Newtonsoft.Json", dep.getName());
        assertEquals("13.0.3", dep.getVersion());
        assertEquals(Language.CSHARP, dep.getLanguage());
        assertEquals(BuildFileType.CSPROJ, dep.getBuildFileType());
    }

    @Test
    void skipsComponentsWithUnknownPurlType() throws Exception {
        String json = "{\"bomFormat\":\"CycloneDX\",\"components\":[" +
                "{\"type\":\"library\",\"name\":\"some-go-lib\"," +
                "\"version\":\"1.0.0\",\"purl\":\"pkg:golang/some-go-lib@1.0.0\"}," +
                "{\"type\":\"library\",\"name\":\"requests\"," +
                "\"version\":\"2.31.0\",\"purl\":\"pkg:pypi/requests@2.31.0\"}" +
                "]}";

        List<Dependency> result = parser.parse(json);

        assertEquals(1, result.size());
        assertEquals("requests", result.get(0).getName());
    }

    @Test
    void skipsComponentsWithoutPurl() throws Exception {
        String json = "{\"bomFormat\":\"CycloneDX\",\"components\":[" +
                "{\"type\":\"file\",\"name\":\"some-file.jar\"}," +
                "{\"type\":\"library\",\"name\":\"express\"," +
                "\"version\":\"4.18.2\",\"purl\":\"pkg:npm/express@4.18.2\"}" +
                "]}";

        List<Dependency> result = parser.parse(json);

        assertEquals(1, result.size());
        assertEquals("express", result.get(0).getName());
    }

    @Test
    void parseMultipleComponentsFromDifferentEcosystems() throws Exception {
        String json = "{\"bomFormat\":\"CycloneDX\",\"components\":[" +
                "{\"type\":\"library\",\"group\":\"org.slf4j\",\"name\":\"slf4j-api\"," +
                "\"version\":\"2.0.17\",\"purl\":\"pkg:maven/org.slf4j/slf4j-api@2.0.17\"}," +
                "{\"type\":\"library\",\"name\":\"requests\"," +
                "\"version\":\"2.31.0\",\"purl\":\"pkg:pypi/requests@2.31.0\"}," +
                "{\"type\":\"library\",\"name\":\"express\"," +
                "\"version\":\"4.18.2\",\"purl\":\"pkg:npm/express@4.18.2\"}" +
                "]}";

        List<Dependency> result = parser.parse(json);

        assertEquals(3, result.size());
    }

    @Test
    void returnsEmptyListForEmptyComponents() throws Exception {
        String json = "{\"bomFormat\":\"CycloneDX\",\"components\":[]}";

        List<Dependency> result = parser.parse(json);

        assertTrue(result.isEmpty());
    }
}
