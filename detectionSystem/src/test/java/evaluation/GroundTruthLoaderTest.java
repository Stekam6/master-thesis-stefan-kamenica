package evaluation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroundTruthLoaderTest {

    private final GroundTruthLoader loader = new GroundTruthLoader();

    @Test
    void loadProject_parsesSampleFile_ignoringCommentsBlankLinesAndExtraColumns() throws IOException {
        Path csv = Path.of("src/test/resources/evaluation/sample-ground-truth.csv");

        List<Entry> entries = loader.loadProject(csv);

        // 4 data rows: slf4j (fuzzy), spring-boot-starter-web (pinned),
        // bouncycastle (FUZZY uppercase), junit (pinned w/ extra column).
        assertEquals(4, entries.size());

        Entry first = entries.get(0);
        assertEquals("xxl-job-master", first.projectFolder());
        assertEquals("pom.xml", first.sourceFile());
        assertEquals("org.slf4j:slf4j-api", first.dependency());
        assertEquals(Classification.FUZZY, first.classification());

        // case-insensitive classification
        assertEquals(Classification.FUZZY, entries.get(2).classification());
        // extra column is ignored
        assertEquals(Classification.PINNED, entries.get(3).classification());
        assertEquals("junit:junit", entries.get(3).dependency());
    }

    @Test
    void loadProject_throwsOnInvalidHeader(@TempDir Path tmp) throws IOException {
        Path csv = tmp.resolve("ground-truth.csv");
        Files.writeString(csv, "wrong;header;here;version;classification\n");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> loader.loadProject(csv));
        assertTrue(ex.getMessage().contains("Invalid header"));
    }

    @Test
    void loadProject_throwsWhenGroundTruthContainsUnknown(@TempDir Path tmp) throws IOException {
        Path csv = tmp.resolve("ground-truth.csv");
        Files.writeString(csv,
                "projectFolder;sourceFile;dependency;version;classification\n"
                        + "mod;pom.xml;g:a;1.0;unknown\n");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> loader.loadProject(csv));
        assertTrue(ex.getMessage().contains("UNKNOWN is not allowed"));
    }

    @Test
    void loadAll_picksUpGroundTruthFilesAcrossProjects(@TempDir Path projectsRoot) throws IOException {
        Path projA = Files.createDirectories(projectsRoot.resolve("project-a"));
        Path projB = Files.createDirectories(projectsRoot.resolve("project-b"));
        Files.createDirectories(projectsRoot.resolve("project-without-gt"));

        Files.writeString(projA.resolve("ground-truth.csv"),
                "projectFolder;sourceFile;dependency;version;classification\n"
                        + "project-a;pom.xml;g:a;1.0;pinned\n");
        Files.writeString(projB.resolve("ground-truth.csv"),
                "projectFolder;sourceFile;dependency;version;classification\n"
                        + "project-b;pom.xml;g:b;1.+;fuzzy\n"
                        + "project-b;build.gradle;g:c;2.0;pinned\n");

        var result = loader.loadAll(projectsRoot);

        assertEquals(2, result.size());
        assertEquals(1, result.get("project-a").size());
        assertEquals(2, result.get("project-b").size());
    }
}
