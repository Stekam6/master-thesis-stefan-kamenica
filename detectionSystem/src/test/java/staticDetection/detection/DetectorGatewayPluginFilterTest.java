package staticDetection.detection;

import dynamicDetection.detection.PluginFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class DetectorGatewayPluginFilterTest {

    @Test
    void mavenPluginIsIgnoredByGateway(@TempDir Path tmp) throws Exception {
        Path pom = tmp.resolve("pom.xml");
        Files.writeString(pom, """
                <project>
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

        PluginFilter pluginFilter = new PluginFilter();
        pluginFilter.initialize(List.of(pom));
        DetectorGateway gateway = new DetectorGateway(pluginFilter);

        Dependency plugin = new Dependency(
                Language.JAVA, BuildFileType.POM_XML,
                "org.apache.maven.plugins:maven-jar-plugin", "3.2.0", VersionType.UNKNOWN
        );

        assertNull(gateway.detect(plugin),
                "Maven plugin must be ignored (returns null)");
    }

    @Test
    void gradlePluginIsIgnoredByGateway(@TempDir Path tmp) throws Exception {
        // Use a non-spring plugin id so PinnedDependencyPrefixes doesn't already short-circuit.
        Path gradle = tmp.resolve("build.gradle");
        Files.writeString(gradle, """
                plugins {
                    id 'com.github.johnrengelman.shadow' version '8.1.1'
                }
                """);

        PluginFilter pluginFilter = new PluginFilter();
        pluginFilter.initialize(List.of(gradle));
        DetectorGateway gateway = new DetectorGateway(pluginFilter);

        Dependency shadowPlugin = new Dependency(
                Language.JAVA, BuildFileType.BUILD_GRADLE,
                "com.github.johnrengelman.shadow", "8.1.1", VersionType.UNKNOWN
        );

        assertNull(gateway.detect(shadowPlugin),
                "Gradle plugin must be ignored (returns null)");
    }

    @Test
    void npmPackageNamedLikePluginIsNotFilteredByPluginFilter() {
        // PluginFilter is restricted to Maven/Gradle build files; an npm package
        // whose name happens to contain "plugin" must not be treated as a plugin.
        PluginFilter pluginFilter = new PluginFilter();
        pluginFilter.initialize(List.of()); // no Maven/Gradle files

        Dependency npmPkg = new Dependency(
                Language.NODE_JS, BuildFileType.PACKAGE_JSON,
                "eslint-plugin-react", "7.33.2", VersionType.UNKNOWN
        );

        assertFalse(pluginFilter.isPlugin(npmPkg),
                "npm package must not be classified as plugin");
    }

    @Test
    void springDependencyIsClassifiedAsPinnedByGateway() throws Exception {
        DetectorGateway gateway = new DetectorGateway();

        Dependency springDep = new Dependency(
                Language.JAVA, BuildFileType.POM_XML,
                "org.springframework.boot:spring-boot-starter-web", "3.2.0", VersionType.UNKNOWN
        );

        assertEquals(VersionType.PINNED, gateway.detect(springDep),
                "Spring dependencies must be classified as PINNED directly");
    }
}
