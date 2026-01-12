package staticDetection.parsing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import staticDetection.mapping.GithubToMetaModelMapper;
import staticDetection.model.Dependency;

import java.nio.file.Path;
import java.util.List;

public class GithubParser implements BuildFileParser {

    private final YAMLMapper yamlMapper = new YAMLMapper();
    private final GithubToMetaModelMapper mapper = new GithubToMetaModelMapper();

    @Override
    public boolean supports(Path file) {
        Path parent = file.getParent();
        if (parent == null) return false;

        String path = parent.toString().replace("\\", "/").toLowerCase();
        return path.contains(".github/workflows");
    }

    @Override
    public List<Dependency> parse(Path file) throws Exception {
        JsonNode root = yamlMapper.readTree(file.toFile());
        return mapper.map(root);
    }
}
