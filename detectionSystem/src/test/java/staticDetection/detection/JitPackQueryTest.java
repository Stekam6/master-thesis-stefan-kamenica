// ABOUTME: Tests for JitPack repository lookup as fallback when Maven Central and Google Maven return UNKNOWN.
// ABOUTME: Verifies that GitHub-hosted dependencies are correctly detected as PINNED.
package staticDetection.detection;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JitPackQueryTest {

    private final GradleDetector detector = new GradleDetector();

    @BeforeAll
    static void setup() {
        AbstractMavenGradleDetector.setDebugEnabled(false);
        AbstractMavenGradleDetector.setUnknownLoggingEnabled(false);
    }

    @Test
    void detectPinnedJitPackDependency() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.BUILD_GRADLE,
                "com.github.clans:fab",
                "1.6.4",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "com.github.clans:fab:1.6.4 should be PINNED via JitPack");
    }

    @Test
    void detectPinnedJitPackNextcloudSSO() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.BUILD_GRADLE,
                "com.github.nextcloud:Android-SingleSignOn",
                "1.1.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "com.github.nextcloud:Android-SingleSignOn:1.1.0 should be PINNED via JitPack");
    }

    @Test
    void detectPinnedJitPackColorPreference() throws Exception {
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.BUILD_GRADLE,
                "com.github.kizitonwose.colorpreference:support",
                "1.0.6",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "com.github.kizitonwose.colorpreference:support:1.0.6 should be PINNED via JitPack");
    }

    @Test
    void detectPinnedViaMavenDetector() throws Exception {
        MavenDetector mavenDetector = new MavenDetector();
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.POM_XML,
                "com.github.clans:fab",
                "1.6.4",
                VersionType.UNKNOWN
        );

        VersionType result = mavenDetector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "MavenDetector should also find com.github.clans:fab:1.6.4 via JitPack fallback");
    }
}
