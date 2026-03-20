package staticDetection.parsing;

import org.junit.jupiter.api.Test;
import staticDetection.model.Dependency;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MavenPomParserTest {

    private final MavenPomParser parser = new MavenPomParser();

    @Test
    void resolvesVersionsFromParentDependencyManagement() throws Exception {
        Path childPom = Path.of("src/test/resources/multi-module/child-module/pom.xml");

        List<Dependency> dependencies = parser.parse(childPom);

        Dependency slf4j = findByName(dependencies, "org.slf4j:slf4j-api");
        assertEquals("2.0.17", slf4j.getVersion());

        Dependency gson = findByName(dependencies, "com.google.code.gson:gson");
        assertEquals("2.13.2", gson.getVersion());
    }

    @Test
    void leavesVersionNullForExternalParent() throws Exception {
        Path childPom = Path.of("src/test/resources/multi-module/child-external-parent/pom.xml");

        List<Dependency> dependencies = parser.parse(childPom);

        Dependency springWeb = findByName(dependencies, "org.springframework:spring-web");
        assertNull(springWeb.getVersion());
    }

    @Test
    void resolvesVersionsViaExplicitRelativePath() throws Exception {
        Path childPom = Path.of("src/test/resources/multi-module-custom-path/modules/child/pom.xml");

        List<Dependency> dependencies = parser.parse(childPom);

        Dependency netty = findByName(dependencies, "io.netty:netty-codec-http");
        assertEquals("4.2.9.Final", netty.getVersion());
    }

    @Test
    void resolvesVersionsFromGrandparentViaChainedParents() throws Exception {
        Path leafPom = Path.of("src/test/resources/multi-module-nested/middle/leaf/pom.xml");

        List<Dependency> dependencies = parser.parse(leafPom);

        Dependency slf4j = findByName(dependencies, "org.slf4j:slf4j-api");
        assertEquals("2.0.17", slf4j.getVersion());

        Dependency gson = findByName(dependencies, "com.google.code.gson:gson");
        assertEquals("2.13.2", gson.getVersion());
    }

    @Test
    void resolvesPlaceholderVersionsUsingParentProperties() throws Exception {
        Path childPom = Path.of("src/test/resources/multi-module/child-module/pom.xml");

        List<Dependency> dependencies = parser.parse(childPom);

        Dependency plugin = findByName(dependencies, "org.springframework.boot:spring-boot-maven-plugin");
        assertEquals("4.0.1", plugin.getVersion());
    }

    @Test
    void standalonePomWithoutParentWorksNormally() throws Exception {
        Path pom = Path.of("src/test/resources/standalone/pom.xml");

        List<Dependency> dependencies = parser.parse(pom);

        Dependency junit = findByName(dependencies, "junit:junit");
        assertEquals("4.13.2", junit.getVersion());
    }

    private Dependency findByName(List<Dependency> dependencies, String name) {
        return dependencies.stream()
                .filter(d -> d.getName().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError(name + " not found in " + dependencies));
    }
}
