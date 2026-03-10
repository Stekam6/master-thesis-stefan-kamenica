// ABOUTME: Tests for Google Maven repository lookup as fallback when Maven Central returns UNKNOWN.
// ABOUTME: Verifies that AndroidX and Google dependencies are correctly detected as PINNED or FUZZY.
package staticDetection.detection;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GoogleMavenQueryTest {

    private final GradleDetector detector = new GradleDetector();

    @BeforeAll
    static void setup() {
        AbstractMavenGradleDetector.setDebugEnabled(false);
        AbstractMavenGradleDetector.setUnknownLoggingEnabled(false);
    }

    @Test
    void detectPinnedAndroidXAppcompat() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.BUILD_GRADLE,
                "androidx.appcompat:appcompat",
                "1.7.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "androidx.appcompat:appcompat:1.7.0 should be PINNED via Google Maven");
    }

    @Test
    void detectPinnedGoogleMaterial() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.BUILD_GRADLE,
                "com.google.android.material:material",
                "1.12.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "com.google.android.material:material:1.12.0 should be PINNED via Google Maven");
    }

    @Test
    void detectPinnedAndroidXRecyclerView() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.BUILD_GRADLE,
                "androidx.recyclerview:recyclerview",
                "1.4.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "androidx.recyclerview:recyclerview:1.4.0 should be PINNED via Google Maven");
    }

    @Test
    void detectFuzzyAndroidXVersion() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.BUILD_GRADLE,
                "androidx.appcompat:appcompat",
                "1.7",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.FUZZY, result,
                "androidx.appcompat:appcompat:1.7 (partial) should be FUZZY via Google Maven");
    }

    @Test
    void detectPinnedAndroidXCardView() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.BUILD_GRADLE,
                "androidx.cardview:cardview",
                "1.0.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "androidx.cardview:cardview:1.0.0 should be PINNED via Google Maven");
    }

    @Test
    void detectPinnedViaMavenDetector() throws Exception {
        MavenDetector mavenDetector = new MavenDetector();
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "androidx.appcompat:appcompat",
                "1.7.0",
                VersionType.UNKNOWN
        );

        VersionType result = mavenDetector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "MavenDetector should also find androidx.appcompat:appcompat:1.7.0 via Google Maven fallback");
    }
}
