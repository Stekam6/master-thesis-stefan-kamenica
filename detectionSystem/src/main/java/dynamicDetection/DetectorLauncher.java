package dynamicDetection;

import java.util.Arrays;

public class DetectorLauncher {

    private static final String DEFAULT_MODE = "full";

    public static void main(String[] args) throws Exception {
        String mode = DEFAULT_MODE;
        String[] rest = args;

        if (args.length > 0 && args[0].startsWith("--mode=")) {
            mode = args[0].substring("--mode=".length());
            rest = Arrays.copyOfRange(args, 1, args.length);
        } else {
            String env = System.getenv("DETECTOR_MODE");
            if (env != null && !env.isBlank()) {
                mode = env;
            }
        }

        System.out.println("Detector mode: " + mode);

        switch (mode.toLowerCase()) {
            case "light" -> LightMain.main(rest);
            case "full", "dynamic" -> Main.main(rest);
            default -> {
                System.err.println("Unknown mode: '" + mode + "'. Expected 'full' or 'light'.");
                System.exit(2);
            }
        }
    }
}
