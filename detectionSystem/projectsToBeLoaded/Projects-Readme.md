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
