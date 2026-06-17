package dynamicDetection.lightDetection;

import dynamicDetection.detection.DynamicDetectionResult;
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
    void ignoresMavenPluginBlockButDetectsRegularDependency(@TempDir Path tmp) throws IOException {
        Path pom = tmp.resolve("pom.xml");
        Files.writeString(pom, """
                <project>
                  <build>
                    <plugins>
                      <plugin>
                        <groupId>org.apache.maven.plugins</groupId>
                        <artifactId>maven-compiler-plugin</artifactId>
                        <version>3.11.0</version>
                      </plugin>
                    </plugins>
                  </build>
                  <dependencies>
                    <dependency>
                      <groupId>com.google.guava</groupId>
                      <artifactId>guava</artifactId>
                      <version>32.1.2-jre</version>
                    </dependency>
                  </dependencies>
                </project>
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(pom),
                Map.of(
                        "maven-compiler-plugin", "3.11.0",
                        "guava", "32.1.2-jre"
                ),
                tmp.toString()
        );

        assertEquals(1, results.size(),
                "maven-compiler-plugin must be skipped, only guava remains");
        assertEquals("guava", results.get(0).declaredDependency().getName());
    }

    @Test
    void ignoresGradlePluginsBlockButDetectsRegularDependency(@TempDir Path tmp) throws IOException {
        Path gradle = tmp.resolve("build.gradle");
        Files.writeString(gradle, """
                plugins {
                    id 'java'
                    id 'org.springframework.boot' version '3.2.0'
                }

                dependencies {
                    implementation 'com.google.guava:guava:32.1.2-jre'
                }
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(gradle),
                Map.of(
                        "org.springframework.boot", "3.2.0",
                        "guava", "32.1.2-jre"
                ),
                tmp.toString()
        );

        assertEquals(1, results.size(),
                "spring boot plugin block must be skipped, only guava remains");
        assertEquals("guava", results.get(0).declaredDependency().getName());
    }

    @Test
    void ignoresGradleBuildscriptClasspathPlugins(@TempDir Path tmp) throws IOException {
        Path gradle = tmp.resolve("build.gradle");
        Files.writeString(gradle, """
                buildscript {
                    dependencies {
                        classpath 'com.android.tools.build:gradle:8.1.0'
                    }
                }

                dependencies {
                    implementation 'com.google.guava:guava:32.1.2-jre'
                }
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(gradle),
                Map.of(
                        "com.android.tools.build", "8.1.0",
                        "guava", "32.1.2-jre"
                ),
                tmp.toString()
        );

        assertEquals(1, results.size(),
                "buildscript classpath plugin must be skipped, only guava remains");
        assertEquals("guava", results.get(0).declaredDependency().getName());
    }

    @Test
    void detectsRegularDependenciesWhenPluginsAppearAfterDependenciesBlock(@TempDir Path tmp) throws IOException {
        Path pom = tmp.resolve("pom.xml");
        Files.writeString(pom, """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>com.gitlab.pdftk-java</groupId>
                  <version>3.3.2</version>
                  <artifactId>pdftk-java</artifactId>
                  <packaging>jar</packaging>
                  <dependencies>
                    <dependency>
                      <groupId>org.bouncycastle</groupId>
                      <artifactId>bcprov-jdk18on</artifactId>
                      <version>1.72</version>
                    </dependency>
                    <dependency>
                      <groupId>junit</groupId>
                      <artifactId>junit</artifactId>
                      <version>4.12</version>
                      <scope>test</scope>
                    </dependency>
                  </dependencies>
                  <build>
                    <plugins>
                      <plugin>
                        <groupId>org.apache.maven.plugins</groupId>
                        <artifactId>maven-jar-plugin</artifactId>
                        <version>3.2.0</version>
                      </plugin>
                    </plugins>
                  </build>
                </project>
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(pom),
                Map.of(
                        // SbomParser returns Maven names as "group:artifact"
                        "org.bouncycastle:bcprov-jdk18on", "1.72",
                        "junit:junit", "4.12",
                        "org.apache.maven.plugins:maven-jar-plugin", "3.2.0"
                ),
                tmp.toString()
        );

        assertTrue(results.stream().anyMatch(r -> r.declaredDependency().getName().equals("org.bouncycastle:bcprov-jdk18on")),
                "bcprov-jdk18on must be detected");
        assertTrue(results.stream().anyMatch(r -> r.declaredDependency().getName().equals("junit:junit")),
                "junit must be detected");
        assertTrue(results.stream().noneMatch(r -> r.declaredDependency().getName().contains("maven-jar-plugin")),
                "maven-jar-plugin must be filtered");
    }

    @Test
    void classifiesSpringDependenciesAsPinnedWithFullSourceMetadata(@TempDir Path tmp) throws IOException {
        Path pom = tmp.resolve("pom.xml");
        Files.writeString(pom, """
                <project>
                  <dependencies>
                    <dependency>
                      <groupId>org.springframework.boot</groupId>
                      <artifactId>spring-boot-starter-web</artifactId>
                      <version>1.0.0</version>
                    </dependency>
                  </dependencies>
                </project>
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(pom),
                Map.of("org.springframework.boot:spring-boot-starter-web", "3.2.0"),
                tmp.toString()
        );

        assertEquals(1, results.size());
        DynamicDetectionResult springResult = results.get(0);
        assertEquals(VersionType.PINNED, springResult.versionType());
        assertEquals("3.2.0", springResult.installedVersion());
        assertEquals("pom.xml", springResult.sourceFile(),
                "sourceFile must be the actual build file name, not N/A");
    }

    @Test
    void emitsNoResultForSpringDependencyWhenNotPresentInAnyBuildFile(@TempDir Path tmp) throws IOException {
        Path requirements = tmp.resolve("requirements.txt");
        Files.writeString(requirements, """
                tiktoken==0.7.0
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(requirements),
                Map.of(
                        "tiktoken", "0.7.0",
                        "org.springframework.boot:spring-boot-starter-web", "3.2.0"
                ),
                tmp.toString()
        );

        assertEquals(1, results.size(),
                "spring dep is not declared in any build file, so it must not be reported");
        assertEquals("tiktoken", results.get(0).declaredDependency().getName());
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

    @Test
    void emitsExactlyOneResultPerPomDependencyBlockWithCorrectDeclaredVersion(@TempDir Path tmp) throws IOException {
        Path pom = tmp.resolve("pom.xml");
        Files.writeString(pom, """
                <project>
                  <dependencies>
                    <dependency>
                      <groupId>junit</groupId>
                      <artifactId>junit</artifactId>
                      <version>4.12</version>
                    </dependency>
                  </dependencies>
                </project>
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(pom),
                Map.of("junit:junit", "4.12"),
                tmp.toString()
        );

        assertEquals(1, results.size(),
                "exactly one result per <dependency> block, not one per matching line");
        DynamicDetectionResult r = results.get(0);
        assertEquals("junit:junit", r.declaredDependency().getName());
        assertEquals("4.12", r.declaredDependency().getVersion(),
                "declared version must be extracted from the <version> tag of the same block");
        assertEquals(VersionType.PINNED, r.versionType());
    }

    @Test
    void emitsTwoResultsWhenSameDependencyIsDeclaredTwiceInSamePom(@TempDir Path tmp) throws IOException {
        Path pom = tmp.resolve("pom.xml");
        Files.writeString(pom, """
                <project>
                  <dependencyManagement>
                    <dependencies>
                      <dependency>
                        <groupId>junit</groupId>
                        <artifactId>junit</artifactId>
                        <version>4.13</version>
                      </dependency>
                    </dependencies>
                  </dependencyManagement>
                  <dependencies>
                    <dependency>
                      <groupId>junit</groupId>
                      <artifactId>junit</artifactId>
                      <version>4.12</version>
                    </dependency>
                  </dependencies>
                </project>
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(pom),
                Map.of("junit:junit", "4.12"),
                tmp.toString()
        );

        assertEquals(2, results.size(),
                "two textual <dependency> blocks must produce two results");
        assertTrue(results.stream().anyMatch(r -> "4.12".equals(r.declaredDependency().getVersion())),
                "block with version 4.12 must be present");
        assertTrue(results.stream().anyMatch(r -> "4.13".equals(r.declaredDependency().getVersion())),
                "block with version 4.13 must be present");
    }

    @Test
    void doesNotProjectSbomEntriesThatAreOnlySubstringsOfYamlWords(@TempDir Path tmp) throws IOException {
        Path yaml = tmp.resolve(".gitlab-ci.yml");
        Files.writeString(yaml, """
                jobname:
                  script:
                    - deployment
                    - buildkit
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(yaml),
                Map.of(
                        // each name is only a substring of a whole word above
                        "build", "1.0.0",
                        "deploy", "2.0.0"
                ),
                tmp.toString()
        );

        assertTrue(results.isEmpty(),
                "SBOM names that are only substrings of YAML words must not be reported");
    }

    @Test
    void detectsYamlTokenThatResolvesToSbomEntry(@TempDir Path tmp) throws IOException {
        // Recall check: a real dependency coordinate present in a YAML file and in
        // the SBOM must still be detected after reversing the matching direction.
        Path yaml = tmp.resolve(".gitlab-ci.yml");
        Files.writeString(yaml, """
                image: com.xuxueli:xxl-job-admin:2.4.0
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(yaml),
                Map.of("com.xuxueli:xxl-job-admin", "2.4.0"),
                tmp.toString()
        );

        assertEquals(1, results.size());
        assertEquals("com.xuxueli:xxl-job-admin", results.get(0).declaredDependency().getName());
    }

    @Test
    void packageJsonOnlyReportsDeclaredDependenciesAndIgnoresOtherSbomEntries(@TempDir Path tmp) throws IOException {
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
                Map.of(
                        "react", "19.1.1",
                        // present in the SBOM but not declared in this build file
                        "lodash", "4.17.21",
                        "@angular/core", "17.0.0"
                ),
                tmp.toString()
        );

        assertEquals(1, results.size(),
                "only the declared dependency must be reported, not unrelated SBOM entries");
        assertEquals("react", results.get(0).declaredDependency().getName());
    }

    @Test
    void doesNotReportSbomEntriesForYarnrcConfigFile(@TempDir Path tmp) throws IOException {
        Path yarnrc = tmp.resolve(".yarnrc.yml");
        Files.writeString(yarnrc, """
                nodeLinker: node-modules
                yarnPath: .yarn/releases/yarn-4.0.0.cjs
                enableTelemetry: false
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(yarnrc),
                Map.of(
                        "@angular/core", "17.0.0",
                        "@angular/common", "17.0.0"
                ),
                tmp.toString()
        );

        assertTrue(results.isEmpty(),
                "SBOM names absent as whole tokens in .yarnrc.yml must not be reported");
    }

    @Test
    void doesNotReportSbomEntriesForMkdocsConfigFile(@TempDir Path tmp) throws IOException {
        // Regression for the original "mkdocs.yml -> sphinx" false positive.
        Path mkdocs = tmp.resolve("mkdocs.yml");
        Files.writeString(mkdocs, """
                site_name: My Project Docs
                theme:
                  name: readthedocs
                nav:
                  - Home: index.md
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(mkdocs),
                Map.of("sphinx", "7.2.6"),
                tmp.toString()
        );

        assertTrue(results.isEmpty(),
                "sphinx must not be projected onto mkdocs.yml when it is not a declared token");
    }

    @Test
    void emitsResultWithEmptyDeclaredVersionWhenPomDependencyHasNoVersionTag(@TempDir Path tmp) throws IOException {
        Path pom = tmp.resolve("pom.xml");
        Files.writeString(pom, """
                <project>
                  <dependencies>
                    <dependency>
                      <groupId>junit</groupId>
                      <artifactId>junit</artifactId>
                    </dependency>
                  </dependencies>
                </project>
                """);

        List<DynamicDetectionResult> results = detector.detect(
                List.of(pom),
                Map.of("junit:junit", "4.12"),
                tmp.toString()
        );

        assertEquals(1, results.size());
        assertEquals("", results.get(0).declaredDependency().getVersion(),
                "declared version is empty when <version> tag is missing");
        assertEquals(VersionType.UNPINNED, results.get(0).versionType(),
                "missing declared version must be reported as UNPINNED, consistent with the static and full dynamic detectors");
    }
}
