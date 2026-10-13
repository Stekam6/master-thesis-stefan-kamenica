package evaluation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LatexTableMainTest {

    @Test
    void projectDetectorLabels_matchDetectorNamesOfAggregatedTable() {
        assertEquals(List.of("Static", "Hybrid", "Lightweight"), LatexTableMain.projectDetectorLabels());
    }
}
