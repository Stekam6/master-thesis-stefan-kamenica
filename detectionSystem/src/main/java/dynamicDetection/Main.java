package dynamicDetection;
import dynamicDetection.sbom.SbomParser;
import dynamicDetection.sbom.SbomRunner;
import staticDetection.model.Dependency;
import java.util.List;

public class Main {

    private static final String DEFAULT_PROJECT_PATH = ".";

    public static void main(String[] args) {
        String projectPath = args.length > 0 ? args[0] : DEFAULT_PROJECT_PATH;
        System.out.println("Scanning project at: " + projectPath);

        SbomRunner sbomRunner = new SbomRunner();
        SbomParser sbomParser = new SbomParser();
        try {
            String sbomJson = sbomRunner.run(projectPath);
            System.out.println("SBOM scan completed. Output length: " + sbomJson.length() + " characters.");

            List<Dependency> installedDependencies = sbomParser.parse(sbomJson);
            System.out.println("\nParsed " + installedDependencies.size() + " installed dependencies:\n");
            for (Dependency dep : installedDependencies) {
                System.out.println(dep);
            }
        } catch (Exception e) {
            System.err.println("SBOM scan failed: " + e.getMessage());
        }
    }
}
