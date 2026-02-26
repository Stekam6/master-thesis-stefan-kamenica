package staticDetection.mapping;

import com.fasterxml.jackson.databind.JsonNode;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.util.ArrayList;
import java.util.List;

public class GithubToMetaModelMapper {

    private final CommandDependencyParser commandParser = new CommandDependencyParser(BuildFileType.GITHUB_ACTIONS_YML);

    public List<Dependency> map(JsonNode root) {
        List<Dependency> result = new ArrayList<>();

        JsonNode jobs = root.path("jobs");
        if (jobs == null || !jobs.isObject()) {
            return result;
        }

        jobs.fields().forEachRemaining(jobEntry -> {
            JsonNode job = jobEntry.getValue();
            JsonNode steps = job.path("steps");

            if (steps != null && steps.isArray()) {
                for (JsonNode step : steps) {
                    parseStep(step, result);
                }
            }
        });

        return result;
    }

    private void parseStep(JsonNode step, List<Dependency> result) {
        if (step.has("run")) {
            parseRunCommand(step.get("run").asText(), result);
        }
        /*
        if (step.has("uses")) {
            parseUses(step.get("uses").asText(), result);
        }*/
    }

    private void parseRunCommand(String script, List<Dependency> result) {
        String[] lines = script.split("\n");
        for (String line : lines) {
            commandParser.parseCommand(line, result);
        }
    }

    /* Commented out due to architectural decision.
    private void parseUses(String uses, List<Dependency> result) {
        // e.g. actions/checkout@v4
        String name = uses;
        String version = null;

        if (uses.contains("@")) {
            String[] p = uses.split("@", 2);
            name = p[0];
            version = p[1];
        }

        result.add(new Dependency(Language.YAML, BuildFileType.GITHUB_ACTIONS_YML, name, version, VersionType.UNKNOWN));
    }*/
}
