package dynamicDetection;
import dynamicDetection.sbom.SbomRunner;

public class Main {

    private static final String DEFAULT_PROJECT_PATH = ".";

    public static void main(String[] args) {
        String projectPath = args.length > 0 ? args[0] : DEFAULT_PROJECT_PATH;
        System.out.println("Scanning project at: " + projectPath);

        SbomRunner sbomRunner = new SbomRunner();
        try {
            String sbomJson = sbomRunner.run(projectPath);
            System.out.println("SBOM scan completed. Output length: " + sbomJson.length() + " characters.");
            System.out.println(sbomJson);
        } catch (Exception e) {
            System.err.println("SBOM scan failed: " + e.getMessage());
        }
    }
}
