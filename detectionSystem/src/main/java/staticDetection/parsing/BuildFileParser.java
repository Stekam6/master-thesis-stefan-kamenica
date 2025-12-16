package staticDetection.parsing;

import staticDetection.model.Dependency;

import java.nio.file.Path;
import java.util.List;

public interface BuildFileParser {

    boolean supports(Path file);

    List<Dependency> parse(Path file) throws Exception;

}
