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
}
