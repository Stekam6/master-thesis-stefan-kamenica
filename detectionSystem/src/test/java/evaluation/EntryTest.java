package evaluation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EntryTest {

    @Test
    void constructor_storesAllFields() {
        Entry entry = new Entry("xxl-job-admin", "pom.xml",
                "com.xuxueli:xxl-job-core", Classification.FUZZY);

        assertEquals("xxl-job-admin", entry.projectFolder());
        assertEquals("pom.xml", entry.sourceFile());
        assertEquals("com.xuxueli:xxl-job-core", entry.dependency());
        assertEquals(Classification.FUZZY, entry.classification());
    }

    @Test
    void key_combinesThreeFieldsWithPipeSeparator() {
        Entry entry = new Entry("xxl-job-admin", "pom.xml",
                "com.xuxueli:xxl-job-core", Classification.FUZZY);

        assertEquals("xxl-job-admin|pom.xml|com.xuxueli:xxl-job-core", entry.key());
    }

    @Test
    void key_ignoresClassificationForEquality() {
        Entry fuzzy = new Entry("m", "pom.xml", "g:a", Classification.FUZZY);
        Entry pinned = new Entry("m", "pom.xml", "g:a", Classification.PINNED);

        assertEquals(fuzzy.key(), pinned.key());
        assertNotEquals(fuzzy, pinned);
    }

    @Test
    void constructor_throwsOnNullFields() {
        assertThrows(NullPointerException.class,
                () -> new Entry(null, "pom.xml", "g:a", Classification.FUZZY));
        assertThrows(NullPointerException.class,
                () -> new Entry("m", null, "g:a", Classification.FUZZY));
        assertThrows(NullPointerException.class,
                () -> new Entry("m", "pom.xml", null, Classification.FUZZY));
        assertThrows(NullPointerException.class,
                () -> new Entry("m", "pom.xml", "g:a", null));
    }
}
