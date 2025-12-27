package staticDetection.parsing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import staticDetection.mapping.PackageJsonToMetaModelMapper;
import staticDetection.model.Dependency;

import java.nio.file.Path;
import java.util.List;

public class PackageJsonParser implements BuildFileParser {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final PackageJsonToMetaModelMapper mapper = new PackageJsonToMetaModelMapper();

    @Override
    public boolean supports(Path file) {
        return file.getFileName().toString().equalsIgnoreCase("package.json");
    }

    @Override
    public List<Dependency> parse(Path file) throws Exception {
        JsonNode root = objectMapper.readTree(file.toFile());
        return mapper.map(root);
    }
}
