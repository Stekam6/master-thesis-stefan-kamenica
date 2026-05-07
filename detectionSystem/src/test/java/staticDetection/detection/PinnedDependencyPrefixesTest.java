package staticDetection.detection;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PinnedDependencyPrefixesTest {

    @Test
    void springframeworkCoreDependencyIsPinned() {
        assertTrue(PinnedDependencyPrefixes.isPinnedByName("org.springframework:spring-core"));
    }

    @Test
    void springBootStarterDependencyIsPinned() {
        assertTrue(PinnedDependencyPrefixes.isPinnedByName("org.springframework.boot:spring-boot-starter-web"));
    }

    @Test
    void springCloudDependencyIsPinned() {
        assertTrue(PinnedDependencyPrefixes.isPinnedByName("org.springframework.cloud:spring-cloud-starter"));
    }

    @Test
    void nonSpringJavaDependencyIsNotPinned() {
        assertFalse(PinnedDependencyPrefixes.isPinnedByName("com.google.guava:guava"));
    }

    @Test
    void pythonDependencyIsNotPinned() {
        assertFalse(PinnedDependencyPrefixes.isPinnedByName("django"));
    }

    @Test
    void npmDependencyIsNotPinned() {
        assertFalse(PinnedDependencyPrefixes.isPinnedByName("express"));
    }

    @Test
    void nugetDependencyIsNotPinned() {
        assertFalse(PinnedDependencyPrefixes.isPinnedByName("Newtonsoft.Json"));
    }

    @Test
    void nullNameIsNotPinned() {
        assertFalse(PinnedDependencyPrefixes.isPinnedByName(null));
    }
}
