package dynamicDetection;

import dynamicDetection.detection.DynamicDetectionResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class DynamicDetectionRunnerTest {

    private static final String MINIMAL_MAVEN_SBOM = """
            {
              "bomFormat": "CycloneDX",
              "specVersion": "1.5",
              "components": [
                {
                  "type": "library",
                  "group": "org.apache.commons",
                  "name": "commons-lang3",
                  "version": "3.12.0",
                  "purl": "pkg:maven/org.apache.commons/commons-lang3@3.12.0"
                }
              ]
            }
            """;

    private static final String MINIMAL_POM = """
            <?xml version="1.0" encoding="UTF-8"?>
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <modelVersion>4.0.0</modelVersion>
              <groupId>example</groupId>
              <artifactId>demo</artifactId>
              <version>1.0.0</version>
              <dependencies>
                <dependency>
                  <groupId>org.apache.commons</groupId>
                  <artifactId>commons-lang3</artifactId>
                  <version>3.12.0</version>
                </dependency>
              </dependencies>
            </project>
            """;

    @Test
    void runForAllProcessesProjectsWithSbomAndSkipsThoseWithout(@TempDir Path root) throws Exception {
        // Project A — complete: SBOM + pom.xml → must be processed
        Path projectA = Files.createDirectory(root.resolve("project-a"));
        Files.writeString(projectA.resolve("sbom-output.json"), MINIMAL_MAVEN_SBOM, StandardCharsets.UTF_8);
        Files.writeString(projectA.resolve("pom.xml"), MINIMAL_POM, StandardCharsets.UTF_8);

        // Project B — missing SBOM → must be skipped, batch must continue
        Path projectB = Files.createDirectory(root.resolve("project-b"));
        Files.writeString(projectB.resolve("pom.xml"), MINIMAL_POM, StandardCharsets.UTF_8);

        DynamicDetectionRunner runner = new DynamicDetectionRunner();
        List<DynamicDetectionResult> results = runner.runForAll(root);

        // Batch must not abort: project-a contributes results, project-b is skipped.
        assertFalse(results.isEmpty(), "project-a should contribute at least one result");

        Set<String> projects = results.stream()
                .map(DynamicDetectionResult::sourceProject)
                .collect(Collectors.toSet());

        assertTrue(projects.contains("project-a"),
                "sourceProject should be the project folder name (project-a)");
        assertFalse(projects.contains("project-b"),
                "project-b must be skipped because it has no sbom-output.json");

        // Provenance: file name must be the bare pom.xml, not a path
        assertTrue(results.stream().anyMatch(r -> "pom.xml".equals(r.sourceFile())),
                "sourceFile should be the plain build-file name");
    }

    @Test
    void runForAllTreatsRootAsSingleProjectWhenSbomLiesAtRoot(@TempDir Path root) throws Exception {
        // Root itself is the project (backward-compat single-project mode)
        Files.writeString(root.resolve("sbom-output.json"), MINIMAL_MAVEN_SBOM, StandardCharsets.UTF_8);
        Files.writeString(root.resolve("pom.xml"), MINIMAL_POM, StandardCharsets.UTF_8);

        DynamicDetectionRunner runner = new DynamicDetectionRunner();

        List<Path> resolved = runner.resolveProjectDirs(root);
        assertEquals(1, resolved.size(), "Root containing sbom-output.json must be treated as a single project");
        assertEquals(root, resolved.get(0));

        List<DynamicDetectionResult> results = runner.runForAll(root);
        assertFalse(results.isEmpty(), "Single-project mode must still yield results");

        String expectedProject = root.getFileName().toString();
        assertTrue(results.stream().allMatch(r -> expectedProject.equals(r.sourceProject())),
                "All results must carry the root folder name as sourceProject");
    }
}
