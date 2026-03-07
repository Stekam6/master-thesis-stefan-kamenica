package staticDetection.detection;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GradlePluginQueryTest {

    private final GradleDetector detector = new GradleDetector();

    @BeforeAll
    static void setup() {
        AbstractMavenGradleDetector.setDebugEnabled(false);
        AbstractMavenGradleDetector.setUnknownLoggingEnabled(false);
    }

    @Test
    void detectPinnedGradlePluginOnMavenCentral() throws Exception {
        // spotless is published on Maven Central under com.diffplug.spotless:spotless-plugin-gradle
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.BUILD_GRADLE,
                "com.diffplug.spotless",
                "6.10.0",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "Spotless plugin 6.10.0 should be detected as PINNED via Gradle Plugin Portal marker POM resolution");
    }

    @Test
    void detectPinnedGradlePluginOnlyOnPluginPortal() throws Exception {
        // shadow is only on Gradle Plugin Portal, real artifact: gradle.plugin.com.github.johnrengelman:shadow
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.BUILD_GRADLE,
                "com.github.johnrengelman.shadow",
                "7.1.2",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "Shadow plugin 7.1.2 should be detected as PINNED via Gradle Plugin Portal marker POM resolution");
    }

    @Test
    void detectPinnedGraalvmPlugin() throws Exception {
        // graalvm-native-image is only on Gradle Plugin Portal
        Dependency dependency = new Dependency(
                Language.JAVA,
                BuildFileType.BUILD_GRADLE,
                "org.mikeneck.graalvm-native-image",
                "1.4.1",
                VersionType.UNKNOWN
        );

        VersionType result = detector.detect(dependency);

        assertEquals(VersionType.PINNED, result,
                "graalvm-native-image plugin 1.4.1 should be detected as PINNED via Gradle Plugin Portal marker POM resolution");
    }
}
