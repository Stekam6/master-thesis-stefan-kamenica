package staticDetection.detection;

import org.junit.jupiter.api.Test;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import static org.junit.jupiter.api.Assertions.*;

class DependencyIgnoreListTest {

    @Test
    void springframeworkCoreDependencyIsIgnored() {
        Dependency dep = new Dependency(
                Language.JAVA, BuildFileType.POM_XML,
                "org.springframework:spring-core", "5.3.0", VersionType.UNKNOWN
        );
        assertTrue(DependencyIgnoreList.shouldIgnore(dep));
    }

    @Test
    void springBootStarterDependencyIsIgnored() {
        Dependency dep = new Dependency(
                Language.JAVA, BuildFileType.BUILD_GRADLE,
                "org.springframework.boot:spring-boot-starter-web", "3.1.0", VersionType.UNKNOWN
        );
        assertTrue(DependencyIgnoreList.shouldIgnore(dep));
    }

    @Test
    void springCloudDependencyIsIgnored() {
        Dependency dep = new Dependency(
                Language.JAVA, BuildFileType.POM_XML,
                "org.springframework.cloud:spring-cloud-starter", "2023.0.0", VersionType.UNKNOWN
        );
        assertTrue(DependencyIgnoreList.shouldIgnore(dep));
    }

    @Test
    void nonSpringJavaDependencyIsNotIgnored() {
        Dependency dep = new Dependency(
                Language.JAVA, BuildFileType.POM_XML,
                "com.google.guava:guava", "31.1-jre", VersionType.UNKNOWN
        );
        assertFalse(DependencyIgnoreList.shouldIgnore(dep));
    }

    @Test
    void pythonDependencyIsNotIgnored() {
        Dependency dep = new Dependency(
                Language.PYTHON, BuildFileType.REQUIREMENTS_TXT,
                "django", "4.2", VersionType.UNKNOWN
        );
        assertFalse(DependencyIgnoreList.shouldIgnore(dep));
    }

    @Test
    void npmDependencyIsNotIgnored() {
        Dependency dep = new Dependency(
                Language.NODE_JS, BuildFileType.PACKAGE_JSON,
                "express", "4.18.0", VersionType.UNKNOWN
        );
        assertFalse(DependencyIgnoreList.shouldIgnore(dep));
    }

    @Test
    void nugetDependencyIsNotIgnored() {
        Dependency dep = new Dependency(
                Language.CSHARP, BuildFileType.CSPROJ,
                "Newtonsoft.Json", "13.0.1", VersionType.UNKNOWN
        );
        assertFalse(DependencyIgnoreList.shouldIgnore(dep));
    }
}
