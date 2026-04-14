package dynamicDetection.detection;

import org.junit.jupiter.api.Test;
import staticDetection.model.*;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DynamicDetectorTest {

    private final DynamicDetector detector = new DynamicDetector();

    @Test
    void detectPinnedWhenVersionsMatch() {
        Dependency declared = new Dependency(Language.JAVA, BuildFileType.POM_XML,
                "org.slf4j:slf4j-api", "2.0.17", VersionType.UNKNOWN);
        Map<String, String> installed = Map.of("org.slf4j:slf4j-api", "2.0.17");

        VersionType result = detector.detect(declared, installed);

        assertEquals(VersionType.PINNED, result);
    }

    @Test
    void detectFuzzyWhenVersionsDiffer() {
        Dependency declared = new Dependency(Language.JAVA, BuildFileType.POM_XML,
                "org.slf4j:slf4j-api", "2.0", VersionType.UNKNOWN);
        Map<String, String> installed = Map.of("org.slf4j:slf4j-api", "2.0.17");

        VersionType result = detector.detect(declared, installed);

        assertEquals(VersionType.FUZZY, result);
    }

    @Test
    void detectFuzzyWhenDeclaredHasPrefix() {
        Dependency declared = new Dependency(Language.NODE_JS, BuildFileType.PACKAGE_JSON,
                "react", "^19.2.4", VersionType.UNKNOWN);
        Map<String, String> installed = Map.of("react", "19.2.4");

        VersionType result = detector.detect(declared, installed);

        assertEquals(VersionType.FUZZY, result);
    }

    @Test
    void detectUnknownWhenNotInSbom() {
        Dependency declared = new Dependency(Language.JAVA, BuildFileType.POM_XML,
                "org.example:missing-lib", "1.0.0", VersionType.UNKNOWN);
        Map<String, String> installed = Map.of("org.slf4j:slf4j-api", "2.0.17");

        VersionType result = detector.detect(declared, installed);

        assertEquals(VersionType.UNKNOWN, result);
    }

    @Test
    void detectUnpinnedWhenNoDeclaredVersion() {
        Dependency declared = new Dependency(Language.JAVA, BuildFileType.POM_XML,
                "org.slf4j:slf4j-api", null, VersionType.UNKNOWN);
        Map<String, String> installed = Map.of("org.slf4j:slf4j-api", "2.0.17");

        VersionType result = detector.detect(declared, installed);

        assertEquals(VersionType.UNPINNED, result);
    }

    @Test
    void detectUnpinnedWhenDeclaredVersionIsEmpty() {
        Dependency declared = new Dependency(Language.JAVA, BuildFileType.POM_XML,
                "org.slf4j:slf4j-api", "", VersionType.UNKNOWN);
        Map<String, String> installed = Map.of("org.slf4j:slf4j-api", "2.0.17");

        VersionType result = detector.detect(declared, installed);

        assertEquals(VersionType.UNPINNED, result);
    }

    @Test
    void detectFuzzyWhenPythonRangeVersion() {
        Dependency declared = new Dependency(Language.PYTHON, BuildFileType.REQUIREMENTS_TXT,
                "tiktoken", ">=0.3.3", VersionType.UNKNOWN);
        Map<String, String> installed = Map.of("tiktoken", "0.7.0");

        VersionType result = detector.detect(declared, installed);

        assertEquals(VersionType.FUZZY, result);
    }
}
