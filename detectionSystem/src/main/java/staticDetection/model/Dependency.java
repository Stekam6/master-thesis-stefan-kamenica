package staticDetection.model;

public class Dependency {
    private final Language language;
    private final BuildFileType buildFileType;
    private final String name;
    private String version;
    private final VersionType versionType;

    public Dependency(Language language, BuildFileType buildFileType, String name, String version, VersionType versionType) {
        this.language = language;
        this.buildFileType = buildFileType;
        this.name = name;
        this.version = version;
        this.versionType = versionType;
    }
    @Override
    public String toString() {
        return "Dependency{" +
                "language=" + language +
                ", buildFileType=" + buildFileType +
                ", name='" + name + '\'' +
                ", version='" + version + '\'' +
                ", versionType=" + versionType +
                '}';
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public Language getLanguage() { return language;}

    public String getName() { return name;}

    public BuildFileType getBuildFileType() { return buildFileType;}
}
