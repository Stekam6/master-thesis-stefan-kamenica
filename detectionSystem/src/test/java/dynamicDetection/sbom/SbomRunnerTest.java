package dynamicDetection.sbom;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SbomRunnerTest {

    @Test
    void runReturnsValidCycloneDxJson() throws Exception {
        SbomRunner runner = new SbomRunner();

        String json = runner.run(".");

        assertNotNull(json);
        assertFalse(json.isEmpty());

        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(json);

        assertEquals("CycloneDX", root.get("bomFormat").asText());
        assertTrue(root.has("components"));
        assertTrue(root.get("components").isArray());
        assertTrue(root.get("components").size() > 0);
    }
}
