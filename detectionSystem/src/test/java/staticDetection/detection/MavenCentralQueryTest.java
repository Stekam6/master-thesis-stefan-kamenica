package staticDetection.detection;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MavenCentralQueryTest {

    private final MavenDetector detector = new MavenDetector();

    @BeforeAll
    static void setup() {
        AbstractMavenGradleDetector.setDebugEnabled(false);
        AbstractMavenGradleDetector.setUnknownLoggingEnabled(false);
    }

    @Test
    void detectPinnedVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "org.slf4j:slf4j-api",
                "2.0.9",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result, "Exact version 2.0.9 should be detected as PINNED");
    }

    @Test
    void detectFuzzyVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "org.slf4j:slf4j-api",
                "2.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.FUZZY, result, "Partial version 2.0 should be detected as FUZZY");
    }

    @Test
    void detectUnknownVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "org.slf4j:slf4j-api",
                "99.99.99",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNKNOWN, result, "Non-existent version 99.99.99 should be detected as UNKNOWN");
    }

    @Test
    void detectUnpinnedVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "org.slf4j:slf4j-api",
                null,
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNPINNED, result, "No version should be detected as UNPINNED");
    }

    @Test
    void detectLatestVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "org.slf4j:slf4j-api",
                "LATEST",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.LATEST, result, "LATEST keyword should be detected as LATEST");
    }

    @Test
    void detectLatestVersionWithWildcard() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "org.slf4j:slf4j-api",
                "*",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.LATEST, result, "Wildcard * should be detected as LATEST");
    }

    @Test
    void detectLatestVersionWithRelease() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "org.slf4j:slf4j-api",
                "RELEASE",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.LATEST, result, "RELEASE keyword should be detected as LATEST");
    }

    @Test
    void detectRangeVersionWithBrackets() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "org.slf4j:slf4j-api",
                "[1.0,2.0)",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Maven range syntax [1.0,2.0) should be detected as RANGE");
    }

    @Test
    void detectRangeVersionWithGreaterEquals() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "org.slf4j:slf4j-api",
                ">=2.0.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Range syntax >=2.0.0 should be detected as RANGE");
    }

    @Test
    void detectRangeVersionWithCaret() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "org.slf4j:slf4j-api",
                "^2.0.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Caret syntax ^2.0.0 should be detected as RANGE");
    }

    @Test
    void detectPinnedVersionNotInSolrButOnRepo1() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "org.junit.jupiter:junit-jupiter-engine",
                "6.0.1",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "Version 6.0.1 exists on repo1.maven.org but not in Solr index - should be detected as PINNED");
    }

    @Test
    void detectRangeVersionWithTilde() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "org.slf4j:slf4j-api",
                "~2.0.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Tilde syntax ~2.0.0 should be detected as RANGE");
    }
}
