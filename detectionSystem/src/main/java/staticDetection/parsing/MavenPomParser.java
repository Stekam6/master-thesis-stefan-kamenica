package staticDetection.parsing;


import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;

import java.nio.file.Path;

public class MavenPomParser implements BuildFileParser {

    private final XmlMapper xmlMapper = new XmlMapper();

    @Override
    public boolean supports(Path file) {
        return file.getFileName().toString().equalsIgnoreCase("pom.xml");
    }

    @Override
    public void parse(Path file) throws Exception {
        JsonNode root = xmlMapper.readTree(file.toFile());
        System.out.println("----- RAW JACKSON TREE -----");
        System.out.println(root.toString());
    }

}
