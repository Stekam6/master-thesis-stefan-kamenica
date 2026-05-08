package dynamicDetection.lightDetection;

import java.util.regex.Pattern;

final class VersionTokenExtractor {

    private static final String BOUNDARY = "A-Za-z0-9_.\\-";

    private static final Pattern VERSION_TOKEN = Pattern.compile(
            "(?<![A-Za-z0-9_.\\-])(?:\\^|~|>=|<=|==|=|>|<)?\\d+(?:\\.\\d+){0,3}(?:[._-][A-Za-z0-9]+)*(?![A-Za-z0-9_.\\-])"
    );

    private VersionTokenExtractor() {
    }

    static String extractVersion(String line, String name) {
        var matcher = VERSION_TOKEN.matcher(line);
        while (matcher.find()) {
            String token = matcher.group();
            // Skip if the token is actually part of the name (e.g. "log4j2").
            if (name.contains(token)) continue;
            return token;
        }
        return null;
    }

    static Pattern isolatedPattern(String token) {
        return Pattern.compile(
                "(?<![" + BOUNDARY + "])" + Pattern.quote(token) + "(?![" + BOUNDARY + "])"
        );
    }
}
