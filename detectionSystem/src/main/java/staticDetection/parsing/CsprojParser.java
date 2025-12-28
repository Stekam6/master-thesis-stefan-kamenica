package staticDetection.parsing;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
//import staticDetection.mapping.CsprojToMetaModelMapper;
import staticDetection.mapping.CsprojToMetaModelMapper;
import staticDetection.model.Dependency;

import java.nio.file.Path;
import java.util.List;

public class CsprojParser implements BuildFileParser {

    private final XmlMapper xmlMapper = new XmlMapper();
    private final CsprojToMetaModelMapper mapper = new CsprojToMetaModelMapper();

    @Override
    public boolean supports(Path file) {
        return file.getFileName().toString().endsWith(".csproj");
    }
    @Override
    public List<Dependency> parse(Path file) throws Exception {
        JsonNode root = xmlMapper.readTree(file.toFile());
        return mapper.map(root);
    }
}
