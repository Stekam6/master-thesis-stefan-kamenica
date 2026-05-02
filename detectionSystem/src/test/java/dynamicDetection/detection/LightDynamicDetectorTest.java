package dynamicDetection.detection;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import staticDetection.model.VersionType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LightDynamicDetectorTest {

    private final LightDynamicDetector detector = new LightDynamicDetector();

    @Test
    void detectsPinnedWhenDeclaredVersionMatchesInstalled(@TempDir Path tmp) throws IOException {
        Path packageJson = tmp.resolve("package.json");
        Files.writeString(packageJson, """
                {
                  "dependencies": {
                    "react": "19.1.1"
                  }
                }
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(packageJson),
                Map.of("react", "19.1.1"),
                tmp.toString()
        );

        assertEquals(1, results.size());
        assertEquals(VersionType.PINNED, results.get(0).versionType());
        assertEquals("react", results.get(0).declaredDependency().getName());
    }

    @Test
    void detectsFuzzyWhenDeclaredVersionUsesRangeOperator(@TempDir Path tmp) throws IOException {
        Path packageJson = tmp.resolve("package.json");
        Files.writeString(packageJson, """
                {
                  "dependencies": {
                    "react": "^19.1.1"
                  }
                }
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(packageJson),
                Map.of("react", "19.1.1"),
                tmp.toString()
        );

        assertEquals(1, results.size());
        assertEquals(VersionType.FUZZY, results.get(0).versionType());
    }

    @Test
    void emitsNoResultWhenDependencyIsNotDeclaredInAnyBuildFile(@TempDir Path tmp) throws IOException {
        Path requirements = tmp.resolve("requirements.txt");
        Files.writeString(requirements, """
                tiktoken==0.7.0
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(requirements),
                Map.of("tiktoken", "0.7.0", "numpy", "1.26.4"),
                tmp.toString()
        );

        assertEquals(1, results.size());
        assertEquals("tiktoken", results.get(0).declaredDependency().getName());
    }

    @Test
    void doesNotMatchNameInsideAnotherDependencyToken(@TempDir Path tmp) throws IOException {
        // "requests" must not be matched inside "requests-toolbelt".
        Path requirements = tmp.resolve("requirements.txt");
        Files.writeString(requirements, """
                requests-toolbelt==1.0.0
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(requirements),
                Map.of("requests", "2.31.0"),
                tmp.toString()
        );

        assertTrue(results.isEmpty(),
                "requests should not match inside requests-toolbelt");
    }

    @Test
    void ignoresMatchesInsideCommentedOutLines(@TempDir Path tmp) throws IOException {
        Path requirements = tmp.resolve("requirements.txt");
        Files.writeString(requirements, """
                # tiktoken==0.7.0
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(requirements),
                Map.of("tiktoken", "0.7.0"),
                tmp.toString()
        );

        assertTrue(results.isEmpty(),
                "matches inside pure comment lines must be ignored");
    }
}
