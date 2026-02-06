package staticDetection.detection;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NuGetQueryTest {

    private final NuGetDetector detector = new NuGetDetector();

    @BeforeAll
    static void setup() {
        NuGetDetector.setDebugEnabled(false);
        NuGetDetector.setUnknownLoggingEnabled(false);
    }

    @Test
    void detectPinnedVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Newtonsoft.Json",
                "13.0.3",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result, "Exact version 13.0.3 should be detected as PINNED");
    }

    @Test
    void detectFuzzyVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Newtonsoft.Json",
                "13.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.FUZZY, result, "Partial version 13.0 should be detected as FUZZY");
    }

    @Test
    void detectUnknownVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Newtonsoft.Json",
                "999.999.999",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNKNOWN, result, "Non-existent version 999.999.999 should be detected as UNKNOWN");
    }

    @Test
    void detectUnpinnedVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Newtonsoft.Json",
                null,
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNPINNED, result, "No version should be detected as UNPINNED");
    }

    @Test
    void detectUnpinnedVersionBlank() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Newtonsoft.Json",
                "",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.UNPINNED, result, "Blank version should be detected as UNPINNED");
    }

    @Test
    void detectLatestVersionWithWildcard() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Newtonsoft.Json",
                "*",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.LATEST, result, "Wildcard * should be detected as LATEST");
    }

    @Test
    void detectRangeVersionWithBrackets() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Newtonsoft.Json",
                "[13.0,14.0)",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Bracket range [13.0,14.0) should be detected as RANGE");
    }

    @Test
    void detectRangeVersionWithParenthesis() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Newtonsoft.Json",
                "(13.0,)",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Parenthesis range (13.0,) should be detected as RANGE");
    }

    @Test
    void detectRangeVersionWithGreaterEquals() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Newtonsoft.Json",
                ">=13.0.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Range syntax >=13.0.0 should be detected as RANGE");
    }

    @Test
    void detectRangeVersionWithLessThan() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Newtonsoft.Json",
                "<14.0.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Range syntax <14.0.0 should be detected as RANGE");
    }

    @Test
    void detectRangeVersionWithComma() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Newtonsoft.Json",
                "13.0,14.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Comma range 13.0,14.0 should be detected as RANGE");
    }

    @Test
    void detectPinnedVersionDifferentPackage() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Microsoft.Extensions.Logging",
                "8.0.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result, "Microsoft.Extensions.Logging 8.0.0 should be detected as PINNED");
    }

    @Test
    void detectRangeVersionWithWildcardSuffix() throws Exception {
        Dependency dependency = new Dependency(
                Language.CSHARP,
                BuildFileType.CSPROJ,
                "Newtonsoft.Json",
                "12.*",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.RANGE, result, "Wildcard suffix 12.* should be detected as RANGE");
    }
}
