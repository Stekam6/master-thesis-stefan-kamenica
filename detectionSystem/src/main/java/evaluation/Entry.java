package evaluation;

import java.util.Objects;


 // The combination of projectFolder, sourceFile, dependency
 // uniquely identifies a dependency declaration within a project and is used as the
 // matching key between ground truth and detector results (key())
 // version is only kept as documentation and is not relevant for matching
public record Entry(String projectFolder,
                    String sourceFile,
                    String dependency,
                    Classification classification) {

    public Entry {
        Objects.requireNonNull(projectFolder, "projectFolder must not be null");
        Objects.requireNonNull(sourceFile, "sourceFile must not be null");
        Objects.requireNonNull(dependency, "dependency must not be null");
        Objects.requireNonNull(classification, "classification must not be null");
    }

    //Returns the composite key used for matching ground truth against detector results:
    public String key() {
        return projectFolder + "|" + sourceFile + "|" + dependency;
    }
}
