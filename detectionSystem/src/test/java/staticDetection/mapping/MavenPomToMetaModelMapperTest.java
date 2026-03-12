package staticDetection.mapping;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import org.junit.jupiter.api.Test;
import staticDetection.model.Dependency;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class MavenPomToMetaModelMapperTest {

    private final MavenPomToMetaModelMapper mapper = new MavenPomToMetaModelMapper();
    private final XmlMapper xmlMapper = new XmlMapper();

    private JsonNode parse(String xml) throws Exception {
        return xmlMapper.readTree(xml);
    }

    private List<String> names(List<Dependency> deps) {
        return deps.stream().map(Dependency::getName).collect(Collectors.toList());
    }

    @Test
    void mapsTopLevelDependencies() throws Exception {
        String xml = """
                <project>
                    <dependencies>
                        <dependency>
                            <groupId>org.example</groupId>
                            <artifactId>core</artifactId>
                            <version>1.0</version>
                        </dependency>
                    </dependencies>
                </project>
                """;
        List<Dependency> result = mapper.map(parse(xml));
        assertTrue(names(result).contains("org.example:core"));
    }

    @Test
    void mapsDependencyManagement() throws Exception {
        String xml = """
                <project>
                    <dependencyManagement>
                        <dependencies>
                            <dependency>
                                <groupId>org.example</groupId>
                                <artifactId>managed</artifactId>
                                <version>2.0</version>
                            </dependency>
                        </dependencies>
                    </dependencyManagement>
                </project>
                """;
        List<Dependency> result = mapper.map(parse(xml));
        assertTrue(names(result).contains("org.example:managed"));
    }

    @Test
    void mapsTopLevelBuildPlugins() throws Exception {
        String xml = """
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
                </project>
                """;
        List<Dependency> result = mapper.map(parse(xml));
        assertTrue(names(result).contains("org.apache.maven.plugins:maven-compiler-plugin"));
    }

    @Test
    void mapsPluginManagement() throws Exception {
        String xml = """
                <project>
                    <build>
                        <pluginManagement>
                            <plugins>
                                <plugin>
                                    <groupId>org.apache.maven.plugins</groupId>
                                    <artifactId>maven-surefire-plugin</artifactId>
                                    <version>3.1.2</version>
                                </plugin>
                            </plugins>
                        </pluginManagement>
                    </build>
                </project>
                """;
        List<Dependency> result = mapper.map(parse(xml));
        assertTrue(names(result).contains("org.apache.maven.plugins:maven-surefire-plugin"));
    }

    @Test
    void mapsReportingPlugins() throws Exception {
        String xml = """
                <project>
                    <reporting>
                        <plugins>
                            <plugin>
                                <groupId>org.apache.maven.plugins</groupId>
                                <artifactId>maven-surefire-report-plugin</artifactId>
                                <version>3.1.2</version>
                            </plugin>
                        </plugins>
                    </reporting>
                </project>
                """;
        List<Dependency> result = mapper.map(parse(xml));
        assertTrue(names(result).contains("org.apache.maven.plugins:maven-surefire-report-plugin"));
    }

    @Test
    void mapsProfileBuildPlugins() throws Exception {
        String xml = """
                <project>
                    <profiles>
                        <profile>
                            <id>release</id>
                            <build>
                                <plugins>
                                    <plugin>
                                        <groupId>org.apache.maven.plugins</groupId>
                                        <artifactId>maven-gpg-plugin</artifactId>
                                        <version>3.2.8</version>
                                    </plugin>
                                </plugins>
                            </build>
                        </profile>
                    </profiles>
                </project>
                """;
        List<Dependency> result = mapper.map(parse(xml));
        assertTrue(names(result).contains("org.apache.maven.plugins:maven-gpg-plugin"));
    }

    @Test
    void mapsProfilePluginManagement() throws Exception {
        String xml = """
                <project>
                    <profiles>
                        <profile>
                            <id>release</id>
                            <build>
                                <pluginManagement>
                                    <plugins>
                                        <plugin>
                                            <groupId>org.apache.maven.plugins</groupId>
                                            <artifactId>maven-deploy-plugin</artifactId>
                                            <version>3.1.1</version>
                                        </plugin>
                                    </plugins>
                                </pluginManagement>
                            </build>
                        </profile>
                    </profiles>
                </project>
                """;
        List<Dependency> result = mapper.map(parse(xml));
        assertTrue(names(result).contains("org.apache.maven.plugins:maven-deploy-plugin"));
    }

    @Test
    void mapsProfileDependencies() throws Exception {
        String xml = """
                <project>
                    <profiles>
                        <profile>
                            <id>test</id>
                            <dependencies>
                                <dependency>
                                    <groupId>org.example</groupId>
                                    <artifactId>test-lib</artifactId>
                                    <version>1.0</version>
                                </dependency>
                            </dependencies>
                        </profile>
                    </profiles>
                </project>
                """;
        List<Dependency> result = mapper.map(parse(xml));
        assertTrue(names(result).contains("org.example:test-lib"));
    }

    @Test
    void mapsProfileDependencyManagement() throws Exception {
        String xml = """
                <project>
                    <profiles>
                        <profile>
                            <id>test</id>
                            <dependencyManagement>
                                <dependencies>
                                    <dependency>
                                        <groupId>org.example</groupId>
                                        <artifactId>managed-in-profile</artifactId>
                                        <version>2.0</version>
                                    </dependency>
                                </dependencies>
                            </dependencyManagement>
                        </profile>
                    </profiles>
                </project>
                """;
        List<Dependency> result = mapper.map(parse(xml));
        assertTrue(names(result).contains("org.example:managed-in-profile"));
    }

    @Test
    void resolvesPropertyPlaceholdersInProfilePlugins() throws Exception {
        String xml = """
                <project>
                    <properties>
                        <gpg.version>3.2.8</gpg.version>
                    </properties>
                    <profiles>
                        <profile>
                            <id>release</id>
                            <build>
                                <plugins>
                                    <plugin>
                                        <groupId>org.apache.maven.plugins</groupId>
                                        <artifactId>maven-gpg-plugin</artifactId>
                                        <version>${gpg.version}</version>
                                    </plugin>
                                </plugins>
                            </build>
                        </profile>
                    </profiles>
                </project>
                """;
        List<Dependency> result = mapper.map(parse(xml));
        Dependency gpg = result.stream()
                .filter(d -> d.getName().contains("maven-gpg-plugin"))
                .findFirst().orElseThrow();
        assertEquals("3.2.8", gpg.getVersion());
    }

    @Test
    void mapsMultipleProfilesWithPlugins() throws Exception {
        String xml = """
                <project>
                    <profiles>
                        <profile>
                            <id>release</id>
                            <build>
                                <plugins>
                                    <plugin>
                                        <groupId>org.apache.maven.plugins</groupId>
                                        <artifactId>maven-gpg-plugin</artifactId>
                                        <version>3.2.8</version>
                                    </plugin>
                                </plugins>
                            </build>
                        </profile>
                        <profile>
                            <id>dev</id>
                            <build>
                                <plugins>
                                    <plugin>
                                        <groupId>org.apache.maven.plugins</groupId>
                                        <artifactId>maven-source-plugin</artifactId>
                                        <version>3.4.0</version>
                                    </plugin>
                                </plugins>
                            </build>
                        </profile>
                    </profiles>
                </project>
                """;
        List<Dependency> result = mapper.map(parse(xml));
        List<String> depNames = names(result);
        assertTrue(depNames.contains("org.apache.maven.plugins:maven-gpg-plugin"));
        assertTrue(depNames.contains("org.apache.maven.plugins:maven-source-plugin"));
    }

}
