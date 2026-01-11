package staticDetection.mapping;

import java.util.List;

public class GitlabJob {
    private final String name;
    private final List<String> beforeScript;
    private final List<String> script;
    private final List<String> afterScript;

    public GitlabJob(String name, List<String> beforeScript, List<String> script, List<String> afterScript) {
        this.name = name;
        this.beforeScript = beforeScript;
        this.script = script;
        this.afterScript = afterScript;
    }

    public String getName() {
        return name;
    }

    public List<String> getBeforeScript() {
        return beforeScript;
    }

    public List<String> getScript() {
        return script;
    }

    public List<String> getAfterScript() {
        return afterScript;
    }
}


