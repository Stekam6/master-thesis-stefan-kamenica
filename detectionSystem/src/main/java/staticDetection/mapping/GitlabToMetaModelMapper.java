package staticDetection.mapping;

import com.fasterxml.jackson.databind.JsonNode;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;

import java.util.ArrayList;
import java.util.List;

public class GitlabToMetaModelMapper {

    private final CommandDependencyParser commandParser = new CommandDependencyParser(BuildFileType.GITLAB_CI_YML);

    public List<Dependency> map(JsonNode root) {
        List<Dependency> result = new ArrayList<>();

        List<String> globalBefore = readScriptArray(root.get("before_script"));
        List<String> globalAfter  = readScriptArray(root.get("after_script"));

        List<GitlabJob> jobs = extractJobs(root);

        for (GitlabJob job : jobs) {
            parseLines(globalBefore, result);
            parseLines(job.getBeforeScript(), result);
            parseLines(job.getScript(), result);
            parseLines(job.getAfterScript(), result);
            parseLines(globalAfter, result);
        }

        return result;
    }

    private List<GitlabJob> extractJobs(JsonNode root) {
        List<GitlabJob> jobs = new ArrayList<>();

        root.fieldNames().forEachRemaining(name -> {
            JsonNode node = root.get(name);
            boolean hasCommands = node.has("script") || node.has("before_script") || node.has("after_script");
            //stages, images, variables and so on are being ignored

            if (!node.isObject()) return;
            if (!hasCommands) return;

            List<String> beforeScript = readScriptArray(node.get("before_script"));
            List<String> script = readScriptArray(node.get("script"));
            List<String> afterScript = readScriptArray(node.get("after_script"));
            jobs.add(new GitlabJob(name, beforeScript, script, afterScript));
        });

        return jobs;
    }

    private List<String> readScriptArray(JsonNode node) {
        if (node == null) return null;
        List<String> lines = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode n : node) {
                lines.add(n.asText());
            }
        } else {
            lines.add(node.asText());
        }
        return lines;
    }

    private void parseLines(List<String> lines, List<Dependency> result) {
        if (lines == null) return;
        for (String line : lines) {
            commandParser.parseCommand(line, result);
        }
    }
}
