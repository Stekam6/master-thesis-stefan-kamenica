package staticDetection.parsing;


import staticDetection.loading.FileLoader;
import staticDetection.mapping.BuildGradleToMetaModelMapper;
import staticDetection.model.Dependency;

import java.nio.file.Path;
import java.util.List;

public class BuildGradleParser implements BuildFileParser {

    private final BuildGradleToMetaModelMapper mapper = new BuildGradleToMetaModelMapper();

    @Override
    public boolean supports(Path file) {
        return file.getFileName().toString().equalsIgnoreCase("build.gradle");
    }

    @Override
    public List<Dependency> parse(Path file) throws Exception {
        List<String> lines = FileLoader.readAllLines(file);
        return mapper.map(lines);
    }


}
