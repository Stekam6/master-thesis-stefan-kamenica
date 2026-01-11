package staticDetection.parsing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import staticDetection.mapping.GitlabToMetaModelMapper;
import staticDetection.model.Dependency;

import java.nio.file.Path;
import java.util.List;

public class GitlabParser implements BuildFileParser {

    private final YAMLMapper yamlMapper = new YAMLMapper();
    private final GitlabToMetaModelMapper mapper = new GitlabToMetaModelMapper();

    @Override
    public boolean supports(Path file) {
        return file.getFileName().toString().equalsIgnoreCase(".gitlab-ci.yml") || file.getFileName().toString().equalsIgnoreCase(".gitlab-ci.yaml");
    }

    @Override
    public List<Dependency> parse(Path file) throws Exception {
        JsonNode root = yamlMapper.readTree(file.toFile());
        return mapper.map(root);
    }
}
