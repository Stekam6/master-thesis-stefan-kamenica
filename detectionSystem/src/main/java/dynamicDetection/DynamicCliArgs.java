package dynamicDetection;

final class DynamicCliArgs {

    private DynamicCliArgs() {
    }

    static String resolveRootArg(String[] args, String defaultRoot) {
        if (args == null) return defaultRoot;
        for (String a : args) {
            if (a == null || a.isBlank()) continue;
            if (a.startsWith("-")) continue;
            return a;
        }
        return defaultRoot;
    }

    static boolean resolveVerbose(String[] args) {
        if (args == null) return false;
        for (String a : args) {
            if (a == null) continue;
            if (a.equals("--verbose") || a.equals("-v")) {
                return true;
            }
        }
        return false;
    }
}
