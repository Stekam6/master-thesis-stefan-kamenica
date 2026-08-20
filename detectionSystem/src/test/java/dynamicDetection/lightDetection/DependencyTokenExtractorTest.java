package dynamicDetection.lightDetection;

import org.junit.jupiter.api.Test;
import staticDetection.model.BuildFileType;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DependencyTokenExtractorTest {

    private static DependencyTokenExtractor.Candidate findByPrimary(
            List<DependencyTokenExtractor.Candidate> candidates, String primary) {
        return candidates.stream()
                .filter(c -> c.primaryName().equals(primary))
                .findFirst()
                .orElse(null);
    }

    @Test
    void pomXmlDelegatesToBlockExtractorAndYieldsCoordinate() {
        List<String> lines = List.of(
                "<dependency>",
                "<groupId>org.apache.commons</groupId>",
                "<artifactId>commons-lang3</artifactId>",
                "<version>3.12.0</version>",
                "</dependency>"
        );

        List<DependencyTokenExtractor.Candidate> result =
                DependencyTokenExtractor.extract(BuildFileType.POM_XML, lines);

        assertEquals(1, result.size());
        DependencyTokenExtractor.Candidate c = result.get(0);
        assertEquals("org.apache.commons:commons-lang3", c.primaryName());
        assertEquals("commons-lang3", c.fallbackName());
        assertEquals("3.12.0", c.declaredVersion());
    }

    @Test
    void packageJsonExtractsOnlyDependencySectionEntries() {
        List<String> lines = List.of(
                "{",
                "\"name\": \"my-app\",",
                "\"version\": \"1.0.0\",",
                "\"dependencies\": {",
                "\"react\": \"^19.2.4\",",
                "\"leaflet\": \"^1.9.4\"",
                "},",
                "\"devDependencies\": {",
                "\"eslint\": \"^9.39.2\"",
                "}",
                "}"
        );

        List<DependencyTokenExtractor.Candidate> result =
                DependencyTokenExtractor.extract(BuildFileType.PACKAGE_JSON, lines);

        // "name"/"version" are top-level meta keys and must NOT be picked up.
        assertNull(findByPrimary(result, "my-app"));
        assertNull(findByPrimary(result, "name"));

        DependencyTokenExtractor.Candidate react = findByPrimary(result, "react");
        assertNotNull(react);
        assertEquals("^19.2.4", react.declaredVersion());

        assertNotNull(findByPrimary(result, "leaflet"));
        assertNotNull(findByPrimary(result, "eslint"));
        assertEquals(3, result.size());
    }

    @Test
    void requirementsTxtExtractsNameAndSkipsOptions() {
        List<String> lines = List.of(
                "httpx==0.25.2",
                "numpy",
                "-r base.txt",
                "git+https://example.com/foo.git"
        );

        List<DependencyTokenExtractor.Candidate> result =
                DependencyTokenExtractor.extract(BuildFileType.REQUIREMENTS_TXT, lines);

        assertEquals(2, result.size());
        assertNotNull(findByPrimary(result, "httpx"));
        DependencyTokenExtractor.Candidate numpy = findByPrimary(result, "numpy");
        assertNotNull(numpy);
        assertEquals("", numpy.declaredVersion());
    }

    @Test
    void requirementsTxtKeepsExactPinCleanAndRangesVerbatim() {
        List<String> lines = List.of(
                "httpx==0.25.2",
                "flask>=1.0",
                "Django~=4.2.0",
                "requests[security]==2.8.1",
                "urllib3<2",
                "certifi"
        );

        List<DependencyTokenExtractor.Candidate> result =
                DependencyTokenExtractor.extract(BuildFileType.REQUIREMENTS_TXT, lines);

        // An exact "==" pin yields a clean version so it can match the installed one.
        assertEquals("0.25.2", findByPrimary(result, "httpx").declaredVersion());
        assertEquals("2.8.1", findByPrimary(result, "requests").declaredVersion());
        // Any other comparator or range is kept verbatim so it never equals the installed version.
        assertEquals(">=1.0", findByPrimary(result, "flask").declaredVersion());
        assertEquals("~=4.2.0", findByPrimary(result, "Django").declaredVersion());
        assertEquals("<2", findByPrimary(result, "urllib3").declaredVersion());
        // No specifier at all stays empty.
        assertEquals("", findByPrimary(result, "certifi").declaredVersion());
    }

    @Test
    void csprojExtractsPackageReferenceIncludeAndVersion() {
        List<String> lines = List.of(
                "<PackageReference Include=\"NAudio\" Version=\"2.2.1\" />",
                "<PackageReference Include=\"Microsoft.Extensions.Options\" Version=\"10.0.0\" />"
        );

        List<DependencyTokenExtractor.Candidate> result =
                DependencyTokenExtractor.extract(BuildFileType.CSPROJ, lines);

        assertEquals(2, result.size());
        DependencyTokenExtractor.Candidate naudio = findByPrimary(result, "NAudio");
        assertNotNull(naudio);
        assertEquals("2.2.1", naudio.declaredVersion());
    }

    @Test
    void gradleExtractsCoordinateWithGroupArtifactAndVersion() {
        List<String> lines = List.of(
                "implementation 'com.google.code.gson:gson:2.11.0'",
                "testImplementation \"junit:junit:4.13.2\""
        );

        List<DependencyTokenExtractor.Candidate> result =
                DependencyTokenExtractor.extract(BuildFileType.BUILD_GRADLE, lines);

        DependencyTokenExtractor.Candidate gson = findByPrimary(result, "com.google.code.gson:gson");
        assertNotNull(gson);
        assertEquals("gson", gson.fallbackName());
        assertEquals("2.11.0", gson.declaredVersion());

        DependencyTokenExtractor.Candidate junit = findByPrimary(result, "junit:junit");
        assertNotNull(junit);
        assertEquals("4.13.2", junit.declaredVersion());
    }

    @Test
    void genericYamlTokenizesCoordinatesAndScopedNames() {
        List<String> lines = List.of(
                "image: com.xuxueli:xxl-job-admin",
                "- @angular/common"
        );

        List<DependencyTokenExtractor.Candidate> result =
                DependencyTokenExtractor.extract(BuildFileType.GITLAB_CI_YML, lines);

        DependencyTokenExtractor.Candidate coord = findByPrimary(result, "com.xuxueli:xxl-job-admin");
        assertNotNull(coord);
        assertEquals("xxl-job-admin", coord.fallbackName());

        assertNotNull(findByPrimary(result, "@angular/common"));
    }

    @Test
    void candidateNormalizesBlankAndDuplicateFallback() {
        DependencyTokenExtractor.Candidate sameFallback =
                new DependencyTokenExtractor.Candidate("react", "react", null);
        assertNull(sameFallback.fallbackName());
        assertEquals("", sameFallback.declaredVersion());

        DependencyTokenExtractor.Candidate blankFallback =
                new DependencyTokenExtractor.Candidate("react", "   ", "1.0.0");
        assertNull(blankFallback.fallbackName());
        assertTrue(blankFallback.declaredVersion().equals("1.0.0"));
    }
}
