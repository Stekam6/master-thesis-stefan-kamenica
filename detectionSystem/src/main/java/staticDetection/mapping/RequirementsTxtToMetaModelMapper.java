package staticDetection.mapping;

import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.util.ArrayList;
import java.util.List;

public class RequirementsTxtToMetaModelMapper {

    public List<Dependency> map(List<String> lines) {

        List<Dependency> result = new ArrayList<>();

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            Dependency dependency = mapLine(trimmed);
            result.add(dependency);

        }
        return result;
    }

    private Dependency mapLine(String line){
        String name;
        String version = null;

        if (line.contains("==")) {
            String[] parts = line.split("==", 2);
            name = parts[0];
            version = parts[1];
        } else if (line.contains(">=")) {
            String[] parts = line.split(">=", 2);
            name = parts[0];
            version = ">=" + parts[1];
        } else if (line.contains("<=")) {
            String[] parts = line.split("<=", 2);
            name = parts[0];
            version = "<=" + parts[1];
        } else if (line.contains("~=")) {
            String[] parts = line.split("~=", 2);
            name = parts[0];
            version = "~=" + parts[1];
        } else if (line.contains(">")) {
            String[] parts = line.split(">", 2);
            name = parts[0];
            version = ">" + parts[1];
        } else if (line.contains("<")) {
            String[] parts = line.split("<", 2);
            name = parts[0];
            version = "<" + parts[1];
        } else if (line.contains("!=")) {
            String[] parts = line.split("!=", 2);
            name = parts[0];
            version = "!=" + parts[1];
        } else {
            name = line; // unpinned
        }

        name = name.trim();
        if (version != null) {
            version = version.trim();
        }

        return new Dependency(
                Language.PYTHON,
                BuildFileType.REQUIREMENTS_TXT,
                name,
                version,
                VersionType.UNKNOWN
        );
    }
}