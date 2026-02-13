package staticDetection.parsing;

import org.junit.jupiter.api.Test;
import staticDetection.model.Dependency;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class GitlabParserTest {

    private final GitlabParser parser = new GitlabParser();

    @Test
    void globalScriptsAreNotDuplicatedAcrossJobs() throws Exception {
        Path testFile = Paths.get("../projectsToBeLoaded/ProjectTestGitLab/.gitlab-ci.yml");
        List<Dependency> dependencies = parser.parse(testFile);

        // flask==2.3.2 is in global before_script — should appear exactly once
        List<Dependency> flaskDeps = dependencies.stream()
                .filter(d -> "flask".equals(d.getName()))
                .collect(Collectors.toList());

        assertEquals(1, flaskDeps.size(),
                "Global before_script dependency 'flask' should appear exactly once, but appeared " + flaskDeps.size() + " times");

        // pandas~=2.1 is in global after_script — should appear exactly once
        List<Dependency> pandasDeps = dependencies.stream()
                .filter(d -> "pandas".equals(d.getName()))
                .collect(Collectors.toList());

        assertEquals(1, pandasDeps.size(),
                "Global after_script dependency 'pandas' should appear exactly once, but appeared " + pandasDeps.size() + " times");
    }
}
