package staticDetection.parsing;

import java.nio.file.Path;

public interface BuildFileParser {

    boolean supports(Path file);

    void parse(Path file) throws Exception;

}
