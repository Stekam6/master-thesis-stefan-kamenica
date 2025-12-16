package staticDetection.parsing;

import staticDetection.loader.FileLoader;
import staticDetection.mapping.RequirementsTxtToMetaModelMapper;
import staticDetection.model.BuildFileType;
import staticDetection.model.Dependency;
import staticDetection.model.Language;
import staticDetection.model.VersionType;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class RequirementsTxtParser implements BuildFileParser {

    private final RequirementsTxtToMetaModelMapper mapper = new RequirementsTxtToMetaModelMapper();

    @Override
    public boolean supports(Path file) {
        return file.getFileName().toString().equalsIgnoreCase("requirements.txt");
    }

    @Override
    public List<Dependency> parse(Path file) throws Exception {
        List<String> lines = FileLoader.readAllLines(file);
        return mapper.map(lines);
    }
}
