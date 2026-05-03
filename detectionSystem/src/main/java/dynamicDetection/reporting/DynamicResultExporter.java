package dynamicDetection.reporting;

import dynamicDetection.detection.DynamicDetectionResult;

import java.io.IOException;
import java.util.List;

public interface DynamicResultExporter {
    void export(List<DynamicDetectionResult> results, String filePath) throws IOException;
}
