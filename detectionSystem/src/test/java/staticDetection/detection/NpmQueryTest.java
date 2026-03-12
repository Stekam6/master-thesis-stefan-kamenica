package staticDetection.detection;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NpmQueryTest {

    private final NpmDetector detector = new NpmDetector();

    @BeforeAll
    static void setup() {
        NpmDetector.setDebugEnabled(false);
        NpmDetector.setUnknownLoggingEnabled(false);
    }

    @Test
    void detectPinnedVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                "4.17.21",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result, "Exact version 4.17.21 should be detected as PINNED");
    }

    @Test
    void detectFuzzyVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                "4.17",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.FUZZY, result, "Partial version 4.17 should be detected as FUZZY");
    }

    @Test
    void detectUnknownVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                "99.99.99",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNKNOWN, result, "Non-existent version 99.99.99 should be detected as UNKNOWN");
    }

    @Test
    void detectUnpinnedVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                null,
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNPINNED, result, "No version should be detected as UNPINNED");
    }

    @Test
    void detectLatestVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                "latest",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.LATEST, result, "latest keyword should be detected as LATEST");
    }

    @Test
    void detectLatestVersionWithWildcard() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                "*",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.LATEST, result, "Wildcard * should be detected as LATEST");
    }

    @Test
    void detectLatestVersionWithX() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                "x",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.LATEST, result, "x keyword should be detected as LATEST");
    }

    @Test
    void detectRangeVersionWithCaret() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                "^4.17.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Caret syntax ^4.17.0 should be detected as RANGE");
    }

    @Test
    void detectRangeVersionWithTilde() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                "~4.17.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Tilde syntax ~4.17.0 should be detected as RANGE");
    }

    @Test
    void detectRangeVersionWithGreaterEquals() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                ">=4.0.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Range syntax >=4.0.0 should be detected as RANGE");
    }

    @Test
    void detectRangeVersionWithXPlaceholder() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                "4.x",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "X placeholder 4.x should be detected as RANGE");
    }

    @Test
    void detectRangeVersionWithOr() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                "4.17.0 || 4.17.21",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "OR syntax || should be detected as RANGE");
    }

    @Test
    void detectRangeVersionWithHyphen() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "lodash",
                "4.0.0 - 4.17.21",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Hyphen range 4.0.0 - 4.17.21 should be detected as RANGE");
    }

    @Test
    void detectWorkspaceProtocolAsUnknown() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "@eternaltwin/core",
                "workspace:^",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNKNOWN, result, "Workspace protocol workspace:^ should be detected as UNKNOWN");
    }

    @Test
    void detectFileProtocolAsUnknown() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "my-local-lib",
                "file:../lib",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNKNOWN, result, "File protocol file:../lib should be detected as UNKNOWN");
    }

    @Test
    void detectLinkProtocolAsUnknown() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "my-linked-lib",
                "link:../lib",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNKNOWN, result, "Link protocol link:../lib should be detected as UNKNOWN");
    }

    @Test
    void detectGitProtocolAsUnknown() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "my-git-lib",
                "git+https://github.com/user/repo.git",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNKNOWN, result, "Git protocol should be detected as UNKNOWN");
    }

    @Test
    void detectScopedPackagePinned() throws Exception {
        Dependency dependency = new Dependency(
                Language.NODE_JS,
                BuildFileType.PACKAGE_JSON,
                "@angular/core",
                "17.0.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result, "Scoped package @angular/core with exact version should be PINNED");
    }
}
