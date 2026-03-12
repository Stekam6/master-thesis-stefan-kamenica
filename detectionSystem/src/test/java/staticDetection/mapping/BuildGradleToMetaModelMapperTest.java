package staticDetection.mapping;
import org.junit.jupiter.api.Test;
import staticDetection.model.Dependency;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class BuildGradleToMetaModelMapperTest {

    private final BuildGradleToMetaModelMapper mapper = new BuildGradleToMetaModelMapper();

    private List<String> names(List<Dependency> deps) {
        return deps.stream().map(Dependency::getName).collect(Collectors.toList());
    }

    @Test
    void skipsCommentedOutDependencies() {
        List<String> lines = Arrays.asList(
                "dependencies {",
                "    implementation 'com.google.code.gson:gson:2.11.0'",
                "    // implementation 'com.codebutchery.android:gpx_lib:1.0.2'",
                "}"
        );
        List<Dependency> result = mapper.map(lines);
        List<String> depNames = names(result);
        assertTrue(depNames.contains("com.google.code.gson:gson"));
        assertFalse(depNames.contains("com.codebutchery.android:gpx_lib"),
                "Commented-out dependencies must not be mapped");
    }

    @Test
    void skipsCommentedOutPlugins() {
        List<String> lines = Arrays.asList(
                "plugins {",
                "    id 'com.android.application' version '8.0.0'",
                "    // id 'org.jetbrains.kotlin.android' version '1.9.0'",
                "}"
        );
        List<Dependency> result = mapper.map(lines);
        List<String> depNames = names(result);
        assertTrue(depNames.contains("com.android.application"));
        assertFalse(depNames.contains("org.jetbrains.kotlin.android"),
                "Commented-out plugins must not be mapped");
    }

    @Test
    void skipsCommentedOutProperties() {
        List<String> lines = Arrays.asList(
                "ext {",
                "    slf4jVersion = '1.7.36'",
                "    // guavaVersion = '31.0'",
                "}",
                "dependencies {",
                "    implementation \"org.slf4j:slf4j-api:${slf4jVersion}\"",
                "}"
        );
        List<Dependency> result = mapper.map(lines);
        List<Dependency> resolved = result.stream()
                .filter(d -> d.getName().equals("org.slf4j:slf4j-api"))
                .collect(Collectors.toList());
        assertEquals(1, resolved.size());
        assertEquals("1.7.36", resolved.get(0).getVersion());
    }

    @Test
    void mapsActiveDependenciesCorrectly() {
        List<String> lines = Arrays.asList(
                "dependencies {",
                "    implementation 'com.github.clans:fab:1.6.4'",
                "    androidTestImplementation 'junit:junit:4.13.2'",
                "}"
        );
        List<Dependency> result = mapper.map(lines);
        List<String> depNames = names(result);
        assertTrue(depNames.contains("com.github.clans:fab"));
        assertTrue(depNames.contains("junit:junit"));
    }
}
