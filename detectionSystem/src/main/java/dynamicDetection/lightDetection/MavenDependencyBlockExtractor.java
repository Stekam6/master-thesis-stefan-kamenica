package dynamicDetection.lightDetection;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MavenDependencyBlockExtractor {

    static final class Block {
        final String groupId;
        final String artifactId;
        final String version;

        Block(String groupId, String artifactId, String version) {
            this.groupId = groupId == null ? "" : groupId;
            this.artifactId = artifactId == null ? "" : artifactId;
            this.version = version == null ? "" : version;
        }

        // Convenience: SBOM-style "group:artifact" key used in {@code installedVersionsByName}
        String coordinate() {
            if (groupId.isEmpty()) return artifactId;
            return groupId + ":" + artifactId;
        }
    }

    private static final Pattern GROUP_ID = Pattern.compile("<groupId>([^<]+)</groupId>");
    private static final Pattern ARTIFACT_ID = Pattern.compile("<artifactId>([^<]+)</artifactId>");
    private static final Pattern VERSION = Pattern.compile("<version>([^<]+)</version>");

    private MavenDependencyBlockExtractor() {
    }

    // Scans the given (already plugin-filtered) lines and returns one {@link Block}
    //per textual {@code <dependency>...</dependency>} occurrence.
    static List<Block> extract(List<String> lines) {
        List<Block> blocks = new ArrayList<>();
        boolean inBlock = false;
        StringBuilder buffer = new StringBuilder();

        for (String line : lines) {
            String trimmed = line.trim();
            if (!inBlock) {
                if (trimmed.startsWith("<dependency>") || trimmed.equals("<dependency>")) {
                    inBlock = true;
                    buffer.setLength(0);
                    buffer.append(line).append('\n');
                    // Handle single-line <dependency>...</dependency>
                    if (trimmed.contains("</dependency>")) {
                        Block b = parseBlock(buffer.toString());
                        if (b != null) blocks.add(b);
                        inBlock = false;
                        buffer.setLength(0);
                    }
                }
            } else {
                buffer.append(line).append('\n');
                if (trimmed.contains("</dependency>")) {
                    Block b = parseBlock(buffer.toString());
                    if (b != null) blocks.add(b);
                    inBlock = false;
                    buffer.setLength(0);
                }
            }
        }
        return blocks;
    }

    private static Block parseBlock(String blockText) {
        String groupId = firstGroup(GROUP_ID, blockText);
        String artifactId = firstGroup(ARTIFACT_ID, blockText);
        String version = firstGroup(VERSION, blockText);
        // A valid declaration requires at least an artifactId.
        if (artifactId == null || artifactId.isBlank()) return null;
        return new Block(groupId, artifactId, version);
    }

    private static String firstGroup(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        if (m.find()) return m.group(1).trim();
        return null;
    }
}
