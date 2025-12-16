package staticDetection.parsing;


import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import staticDetection.mapping.MavenPomToMetaModelMapper;
import staticDetection.model.Dependency;

import java.nio.file.Path;
import java.util.List;

public class MavenPomParser implements BuildFileParser {

    private final XmlMapper xmlMapper = new XmlMapper();
    private final MavenPomToMetaModelMapper mapper = new MavenPomToMetaModelMapper();

    @Override
    public boolean supports(Path file) {
        return file.getFileName().toString().equalsIgnoreCase("pom.xml");
    }

    @Override
    public List<Dependency> parse(Path file) throws Exception {
        // Parse the XML POM into a generic Jackson tree.
        JsonNode root = xmlMapper.readTree(file.toFile());
        System.out.println("----- RAW JACKSON TREE -----");
        System.out.println(root.toString());
        // Map the raw XML tree to the meta-model
        return mapper.map(root);
    }

}
