package staticDetection.detection;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PyPiQueryTest {

    private final PyPiDetector detector = new PyPiDetector();

    @BeforeAll
    static void setup() {
        PyPiDetector.setDebugEnabled(true);
        PyPiDetector.setUnknownLoggingEnabled(false);
    }

    @Test
    void detectPinnedVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.PYTHON,
                BuildFileType.REQUIREMENTS_TXT,
                "requests",
                "2.28.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result, "Exact version 2.28.0 should be detected as PINNED");
    }

    @Test
    void detectFuzzyVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.PYTHON,
                BuildFileType.REQUIREMENTS_TXT,
                "requests",
                "2.28",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.FUZZY, result, "Partial version 2.28 should be detected as FUZZY");
    }

    @Test
    void detectUnknownVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.PYTHON,
                BuildFileType.REQUIREMENTS_TXT,
                "requests",
                "99.99.99",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNKNOWN, result, "Non-existent version 99.99.99 should be detected as UNKNOWN");
    }

    @Test
    void detectUnpinnedVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.PYTHON,
                BuildFileType.REQUIREMENTS_TXT,
                "requests",
                null,
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNPINNED, result, "No version should be detected as UNPINNED");
    }

    @Test
    void detectRangeVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.PYTHON,
                BuildFileType.REQUIREMENTS_TXT,
                "requests",
                ">=2.28.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Range syntax >=2.28.0 should be detected as RANGE");
    }

    @Test
    void detectCompatibleReleaseVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.PYTHON,
                BuildFileType.REQUIREMENTS_TXT,
                "requests",
                "~=2.28.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Compatible release ~=2.28.0 should be detected as RANGE");
    }

    @Test
    void detectLatestVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.PYTHON,
                BuildFileType.REQUIREMENTS_TXT,
                "requests",
                "*",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.LATEST, result, "Wildcard * should be detected as LATEST");
    }
}
