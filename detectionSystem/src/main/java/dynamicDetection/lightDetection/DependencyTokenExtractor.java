package dynamicDetection.lightDetection;

import staticDetection.model.BuildFileType;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Extracts candidate dependency names from build-file lines.
// This implements the "build file -> SBOM" direction of the light detector:
// instead of projecting every SBOM entry onto the file text, first the dependency
// candidates that are actually declared in the file are derived and then
// let the caller look them up in the SBOM.
// The extraction stays purely textual / heuristic (no structured build-tool parsing), preserving the light detector's
// character while removing the false-positive explosion of the reverse approach.
// pom.xml is delegated to MavenDependencyBlockExtractor so that multi-line
// <dependency>...</dependency> declarations yield exactly one candidate each.
final class DependencyTokenExtractor {

    // A dependency candidate discovered in a build file.
    // primaryName: preferred SBOM lookup key (e.g. "group:artifact" or npm package name)
    // fallbackName: secondary key tried if primaryName misses (e.g. artifactId only); null if none
    // declaredVersion: version/range declared in the file; empty string if none
    record Candidate(String primaryName, String fallbackName, String declaredVersion) {
        Candidate {
            declaredVersion = declaredVersion == null ? "" : declaredVersion;
            if (fallbackName != null
                    && (fallbackName.isBlank() || fallbackName.equals(primaryName))) {
                fallbackName = null;
            }
        }
    }

    private static final Set<String> NPM_DEP_SECTIONS = Set.of(
            "dependencies",
            "devDependencies",
            "peerDependencies",
            "optionalDependencies",
            "bundledDependencies",
            "bundleDependencies"
    );

    // "key": "value" entry inside a package.json dependency section.
    private static final Pattern NPM_ENTRY =
            Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"([^\"]*)\"");
    // Leading "<key>": (used to detect dependency-section headers).
    private static final Pattern NPM_SECTION_KEY =
            Pattern.compile("\"([A-Za-z]+)\"\\s*:");

    // Python distribution name at the start of a requirements.txt line.
    private static final Pattern PY_NAME =
            Pattern.compile("^([A-Za-z0-9_][A-Za-z0-9_.\\-]*)");

    // Leading extras group in a requirements specifier, e.g. "[security]".
    private static final Pattern REQ_EXTRAS =
            Pattern.compile("^\\[[^\\]]*\\]");
    // A single exact pin ("==" or PEP 440 "===") with its version.
    private static final Pattern REQ_EXACT_PIN =
            Pattern.compile("^===?\\s*([^\\s,;#]+)$");

    // <PackageReference Include="X" Version="Y" /> attributes (csproj).
    private static final Pattern CSPROJ_INCLUDE =
            Pattern.compile("Include\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern CSPROJ_VERSION =
            Pattern.compile("Version\\s*=\\s*\"([^\"]+)\"");

    // Quoted Gradle coordinate 'group:artifact[:version]'.
    private static final Pattern GRADLE_COORD =
            Pattern.compile("['\"]([A-Za-z0-9_.\\-]+):([A-Za-z0-9_.\\-]+)(?::([^'\"]+))?['\"]");

    // Generic identifier-like token used for YAML (and any other text) files.
    // Captures npm scopes (@scope/name), dotted names and an optional single
    // ":" Maven coordinate suffix (group:artifact).
    private static final Pattern GENERIC_TOKEN =
            Pattern.compile("[@A-Za-z][A-Za-z0-9_.@/]*(?::[A-Za-z0-9_.\\-]+)?");

    private DependencyTokenExtractor() {
    }

    static List<Candidate> extract(BuildFileType type, List<String> lines) {
        return switch (type) {
            case POM_XML -> fromPom(lines);
            case PACKAGE_JSON -> fromPackageJson(lines);
            case REQUIREMENTS_TXT -> fromRequirements(lines);
            case CSPROJ -> fromCsproj(lines);
            case BUILD_GRADLE -> fromGradle(lines);
            case GITLAB_CI_YML, GITHUB_ACTIONS_YML -> fromGeneric(lines);
        };
    }

    private static List<Candidate> fromPom(List<String> lines) {
        List<Candidate> out = new ArrayList<>();
        for (MavenDependencyBlockExtractor.Block block : MavenDependencyBlockExtractor.extract(lines)) {
            out.add(new Candidate(block.coordinate(), block.artifactId, block.version));
        }
        return out;
    }

    private static List<Candidate> fromPackageJson(List<String> lines) {
        List<Candidate> out = new ArrayList<>();
        int braceDepth = 0;
        int sectionDepth = -1; // brace depth at which we entered a dependency section; -1 = outside
        for (String line : lines) {
            String trimmed = line.trim();

            boolean opensDepSection = false;
            if (sectionDepth < 0 && trimmed.contains("{")) {
                Matcher key = NPM_SECTION_KEY.matcher(trimmed);
                if (key.find() && NPM_DEP_SECTIONS.contains(key.group(1))) {
                    opensDepSection = true;
                }
            }

            if (sectionDepth >= 0 && !opensDepSection) {
                Matcher entry = NPM_ENTRY.matcher(line);
                while (entry.find()) {
                    out.add(new Candidate(entry.group(1), null, entry.group(2)));
                }
            }

            braceDepth += countChar(trimmed, '{') - countChar(trimmed, '}');
            if (opensDepSection) {
                sectionDepth = braceDepth;
            } else if (sectionDepth >= 0 && braceDepth < sectionDepth) {
                sectionDepth = -1;
            }
        }
        return out;
    }

    private static List<Candidate> fromRequirements(List<String> lines) {
        List<Candidate> out = new ArrayList<>();
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            // Skip pip options (-r/-e/--hash) and direct URLs / VCS references.
            if (trimmed.startsWith("-")) continue;
            if (trimmed.startsWith("git+") || trimmed.contains("://")) continue;

            Matcher m = PY_NAME.matcher(trimmed);
            if (!m.find()) continue;
            String name = m.group(1);
            String version = requirementsVersion(trimmed.substring(m.end()));
            out.add(new Candidate(name, null, version));
        }
        return out;
    }

    // Extracts the declared version from the part of a requirements.txt line that
    // follows the distribution name. A single exact pin yields the clean version so it
    // can equal the installed version and be classified as PINNED; any other comparator
    // or range (>=, <=, >, <, ~=, !=, compound) is kept verbatim so it never equals the
    // installed version and is classified as FUZZY. No specifier yields an empty version.
    private static String requirementsVersion(String afterName) {
        String spec = afterName.trim();
        Matcher extras = REQ_EXTRAS.matcher(spec);
        if (extras.find()) {
            spec = spec.substring(extras.end()).trim();
        }
        int marker = spec.indexOf(';');
        if (marker >= 0) spec = spec.substring(0, marker).trim();
        int comment = spec.indexOf('#');
        if (comment >= 0) spec = spec.substring(0, comment).trim();
        if (spec.isEmpty()) return "";
        Matcher exact = REQ_EXACT_PIN.matcher(spec);
        if (exact.find()) return exact.group(1);
        return spec;
    }

    private static List<Candidate> fromCsproj(List<String> lines) {
        List<Candidate> out = new ArrayList<>();
        for (String line : lines) {
            if (!line.contains("PackageReference")) continue;
            Matcher inc = CSPROJ_INCLUDE.matcher(line);
            if (!inc.find()) continue;
            String name = inc.group(1);
            Matcher ver = CSPROJ_VERSION.matcher(line);
            String version = ver.find() ? ver.group(1) : "";
            out.add(new Candidate(name, null, version));
        }
        return out;
    }

    private static List<Candidate> fromGradle(List<String> lines) {
        List<Candidate> out = new ArrayList<>();
        for (String line : lines) {
            Matcher m = GRADLE_COORD.matcher(line);
            while (m.find()) {
                String group = m.group(1);
                String artifact = m.group(2);
                String version = m.group(3) != null ? m.group(3) : "";
                out.add(new Candidate(group + ":" + artifact, artifact, version));
            }
        }
        return out;
    }

    private static List<Candidate> fromGeneric(List<String> lines) {
        List<Candidate> out = new ArrayList<>();
        for (String line : lines) {
            Matcher m = GENERIC_TOKEN.matcher(line);
            while (m.find()) {
                String token = m.group();
                String fallback = null;
                int colon = token.indexOf(':');
                if (colon > 0 && colon < token.length() - 1) {
                    fallback = token.substring(colon + 1);
                }
                String version = VersionTokenExtractor.extractVersion(line, token);
                out.add(new Candidate(token, fallback, version != null ? version : ""));
            }
        }
        return out;
    }

    private static int countChar(String s, char c) {
        int count = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == c) count++;
        }
        return count;
    }
}
