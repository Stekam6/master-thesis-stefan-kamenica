package staticDetection.parsing;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import staticDetection.model.Dependency;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class GitlabParserTest {

    private final GitlabParser parser = new GitlabParser();

    @Test
    void globalScriptsAreNotDuplicatedAcrossJobs(@TempDir Path tempDir) throws Exception {
        String yaml = """
                stages:
                  - build
                  - test

                image: python:3.11

                before_script:
                  - pip install flask==2.3.2

                after_script:
                  - pip install pandas~=2.1

                build:
                  stage: build
                  script:
                    - echo "building"

                test:
                  stage: test
                  script:
                    - echo "testing"
                """;

        Path testFile = tempDir.resolve(".gitlab-ci.yml");
        Files.writeString(testFile, yaml);

        List<Dependency> dependencies = parser.parse(testFile);

        List<Dependency> flaskDeps = dependencies.stream()
                .filter(d -> "flask".equals(d.getName()))
                .collect(Collectors.toList());

        assertEquals(1, flaskDeps.size(),
                "Global before_script dependency 'flask' should appear exactly once, but appeared " + flaskDeps.size() + " times");

        List<Dependency> pandasDeps = dependencies.stream()
                .filter(d -> "pandas".equals(d.getName()))
                .collect(Collectors.toList());

        assertEquals(1, pandasDeps.size(),
                "Global after_script dependency 'pandas' should appear exactly once, but appeared " + pandasDeps.size() + " times");
    }
}
