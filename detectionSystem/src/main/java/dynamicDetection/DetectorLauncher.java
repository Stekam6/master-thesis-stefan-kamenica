package dynamicDetection;

import java.util.ArrayList;
import java.util.List;

public class DetectorLauncher {

    private static final String DEFAULT_MODE = "full";
    private static final String MODE_PREFIX = "--mode=";

    public static void main(String[] args) throws Exception {
        String modeFromArgs = null;
        List<String> rest = new ArrayList<>(args.length);
        for (String a : args) {
            if (a != null && a.startsWith(MODE_PREFIX)) {
                modeFromArgs = a.substring(MODE_PREFIX.length());
            } else {
                rest.add(a);
            }
        }

        String mode;
        if (modeFromArgs != null) {
            mode = modeFromArgs;
        } else {
            String env = System.getenv("DETECTOR_MODE");
            mode = (env != null && !env.isBlank()) ? env : DEFAULT_MODE;
        }

        String[] restArr = rest.toArray(new String[0]);

        System.out.println("Detector mode: " + mode);

        switch (mode.toLowerCase()) {
            case "light" -> LightMain.main(restArr);
            case "full", "dynamic" -> Main.main(restArr);
            default -> {
                System.err.println("Unknown mode: '" + mode + "'. Expected 'full' or 'light'.");
                System.exit(2);
            }
        }
    }
}
