package staticDetection.mapping;

import com.fasterxml.jackson.databind.JsonNode;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.util.ArrayList;
import java.util.List;

public class GitlabToMetaModelMapper {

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
            parseCommand(line, result);
        }
    }

    //Command parsing
    private void parseCommand(String line, List<Dependency> result) {
        String trimmed = line.trim();

        if (trimmed.startsWith("pip install ")) {
            parsePip(trimmed, result);
        } else if (trimmed.startsWith("npm install ")) {
            parseNpm(trimmed, result);
        } else if (trimmed.startsWith("dotnet add package ")) {
            parseDotnet(trimmed, result);
        } else if (trimmed.startsWith("mvn dependency:get")) {
            parseMavenDependencyGet(trimmed, result);
        }
    }

    private void parsePip(String line, List<Dependency> result) {
        String args = line.substring("pip install ".length()).trim();
        String[] packages = args.split("\\s+");

        for (String pkg : packages) {
            String name = pkg;
            String version = null;

            if (pkg.contains("==")) {
                String[] p = pkg.split("==", 2);
                name = p[0];
                version = p[1];
            } else if (pkg.contains(">=") || pkg.contains("<=") || pkg.contains("~=") || pkg.contains(">") || pkg.contains("<")) {
                String[] p = pkg.split("(?=[<>~=])", 2);
                name = p[0];
                version = p[1];
            }

            result.add(new Dependency(Language.YAML, BuildFileType.GITLAB_CI_YML, name, version, VersionType.UNKNOWN));
        }
    }

    private void parseNpm(String line, List<Dependency> result) {
        String args = line.substring("npm install ".length()).trim();
        String[] packages = args.split("\\s+");

        for (String pkg : packages) {
            String name = pkg;
            String version = null;

            int lastAt = pkg.lastIndexOf('@');
            if (lastAt > 0) {   // ignore @scope
                name = pkg.substring(0, lastAt);
                version = pkg.substring(lastAt + 1);
            }

            result.add(new Dependency(Language.YAML, BuildFileType.GITLAB_CI_YML, name, version, VersionType.UNKNOWN));
        }
    }

    private void parseDotnet(String line, List<Dependency> result) {
        String[] tokens = line.split("\\s+");
        if (tokens.length < 4) return;

        String name = tokens[3];
        String version = null;

        if (tokens.length >= 6 && tokens[4].equals("--version")) {
            version = tokens[5];
        }

        result.add(new Dependency(Language.YAML, BuildFileType.GITLAB_CI_YML, name, version, VersionType.UNKNOWN));
    }

    private void parseMavenDependencyGet(String line, List<Dependency> result) {
        int idx = line.indexOf("-Dartifact=");
        if (idx == -1) return;

        String coords = line.substring(idx + 11).trim();
        String[] parts = coords.split(":");

        if (parts.length < 2) return;

        String name = parts[0] + ":" + parts[1];
        String version = parts.length >= 3 ? parts[2] : null;

        result.add(new Dependency(Language.YAML, BuildFileType.GITLAB_CI_YML, name, version, VersionType.UNKNOWN));
    }

}
