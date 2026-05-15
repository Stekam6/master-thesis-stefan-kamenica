package evaluation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ClassificationTest {

    @Test
    void fromString_parsesLowercase() {
        assertEquals(Classification.FUZZY, Classification.fromString("fuzzy"));
        assertEquals(Classification.PINNED, Classification.fromString("pinned"));
        assertEquals(Classification.UNKNOWN, Classification.fromString("unknown"));
    }

    @Test
    void fromString_parsesUppercaseAndMixedCase() {
        assertEquals(Classification.FUZZY, Classification.fromString("FUZZY"));
        assertEquals(Classification.PINNED, Classification.fromString("Pinned"));
        assertEquals(Classification.UNKNOWN, Classification.fromString("UnKnOwN"));
    }

    @Test
    void fromString_trimsWhitespace() {
        assertEquals(Classification.FUZZY, Classification.fromString("  fuzzy  "));
    }

    @Test
    void fromString_throwsOnNull() {
        assertThrows(IllegalArgumentException.class, () -> Classification.fromString(null));
    }

    @Test
    void fromString_throwsOnBlank() {
        assertThrows(IllegalArgumentException.class, () -> Classification.fromString("   "));
    }

    @Test
    void fromString_throwsOnUnknownValue() {
        assertThrows(IllegalArgumentException.class, () -> Classification.fromString("maybe"));
    }
}
