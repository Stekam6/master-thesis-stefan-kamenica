package staticDetection.reporting;

import staticDetection.model.DetectionResult;

import java.io.IOException;
import java.util.List;

public interface ResultExporter {

    void export(List<DetectionResult> results, String filePath) throws IOException;
}
