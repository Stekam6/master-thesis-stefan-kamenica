# projectsToBeLoaded

This folder holds the **test projects** that the static and dynamic detectors (hybrid and light) analyze locally.

## Conventions

- Each test project lives in its **own direct subdirectory** of `projectsToBeLoaded/`.
- When using one of the **dynamic Detectors**: The SBOM artifact produced by the CI/CD pipeline (`sbom-output.json`) must be placed at the **top level** of the corresponding project folder.
- Everything else (source tree, build files such as `pom.xml`, `build.gradle`, `requirements.txt`, `package.json`, `*.csproj`, …) is kept as-is inside the project folder.
## Expected layout (SBOM file only if using dynamic detectors)

```
projectsToBeLoaded/
  project-A/
    sbom-output.json        ← pipeline artifact, MUST be at this level
    src/...
  project-B/
    sbom-output.json        ← pipeline artifact, MUST be at this level
    src/...
```

## Ground Truth

Each test project may carry a manually created **`ground-truth.csv`** at its top level (next to `sbom-output.json`). It records the expected classification (`fuzzy` or `pinned`) for every dependency declaration found in the project's build files and is the reference the automatic evaluation compares the detector output against.

### File location

```
projectsToBeLoaded/
  project-A/
    sbom-output.json
    ground-truth.csv        ← optional, one per project
    ...
```

Projects without a `ground-truth.csv` are silently skipped by the evaluation.

### Format

- Delimiter: `;`
- Encoding: UTF-8 (a leading BOM, as produced by Excel, is tolerated)
- Mandatory header (exact column order, case-insensitive):

```
projectFolder;sourceFile;dependency;version;classification
```

- Lines starting with `#` are treated as comments and ignored.
- Empty lines are ignored.
- Extra columns to the right of `classification` are tolerated (useful when exporting from xlsx with notes).

### Column semantics

| Column | Meaning |
|---|---|
| `projectFolder` | The sub-folder/module the dependency was declared in. Must match the detector's `Project Folder` column. |
| `sourceFile` | The build file name, e.g. `pom.xml` or `build.gradle`. Must match the detector's `Source File`. |
| `dependency` | `groupId:artifactId` (Maven/Gradle) or the package name in the build file. |
| `version` | The declared version string — **documentation only**, not used by the matching logic. |
| `classification` | Either `fuzzy` or `pinned`. `unknown` is **not** allowed in the ground truth (reserved for detector output). |

The matching key used by the evaluation is `projectFolder + sourceFile + dependency`. The `version` column exists purely so a human can read the file and remember which dependency a row refers to.

### Example

```csv
# pdftk ground truth
projectFolder;sourceFile;dependency;version;classification
pdftk-master;pom.xml;org.bouncycastle:bcprov-jdk18on;1.72;pinned
pdftk-master;build.gradle;org.bouncycastle:bcprov-jdk18on;1.71;fuzzy
pdftk-master;pom.xml;junit:junit;4.12;pinned
```

## Automatic Evaluation

When a detector finishes, it automatically runs the evaluation against all available `ground-truth.csv` files and writes a per-detector report.

### What happens automatically

Each detector `Main` calls `evaluation.EvaluationMain.runFor(...)` at the end of its run:

| Detector `Main` | Reads | Writes |
|---|---|---|
| `staticDetection.Main` | `detection-results.csv` | `evaluation-results-static.csv` + `.xlsx` |
| `dynamicDetection.Main` | `dynamic-detection-results.csv` | `evaluation-results-full.csv` + `.xlsx` |
| `dynamicDetection.LightMain` | `light-dynamic-detection-results.csv` | `evaluation-results-light.csv` + `.xlsx` |

For every project that has a `ground-truth.csv`, the report lists `TP / FP / TN / FN / UNKNOWN`, plus `precision`, `recall`, `f1` and `coverage`. A `TOTAL` row aggregates all projects (micro-average from summed counts).

### Re-running the evaluation manually

You can re-evaluate without re-running the detector (e.g. after editing a ground-truth file), as long as the corresponding detector result CSV still exists in the working directory (`detectionSystem/`):

- In the IDE: run `evaluation.EvaluationMain` with a single program argument: `static`, `full` or `light` (default: `static`).
- From the command line:

```
mvn -q exec:java -Dexec.mainClass=evaluation.EvaluationMain -Dexec.args="light"
```
