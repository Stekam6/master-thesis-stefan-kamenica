### **Project ID:1**

https://gitlab.com/pdftk-java/pdftk
Changes applied to the pipeline:
* Replaced the container image `openjdk:11` with `eclipse-temurin:11` in the `php-pdftk` and `test` jobs because the original image was no longer available.
* Removed `only: tags` from the `.gradle-job` definition so that the `gradle` and `gradle-7.3` jobs are executed in every pipeline run.

After these modifications, all jobs (`php-pdftk`, `spotless`, `test`, `gradle`, `gradle-7.3`) ran successfully.

These jobs build the project using Gradle and execute the commands:
Installs dependencies defined in `build.gradle` and perform the main build process of the project.

The jobs `php-pdftk` and `test` build the project using Apache Ant and Ivy (`build.xml`, `ivy.xml`).
Since the focus is on Gradle dependency installations, these jobs were not considered in the dependency installation analysis.
The remaining jobs (`nativeimage`, `release`) are used for packaging and deployment.

_Relevant jobs: gradle, gradle-7.3_
### **Project ID:3**

https://gitlab.com/fmd-foss/fmd-server
Turned on instance runners for this project to get the pipeline going.
The only job that installs dependencies relevant for the dependency detector is web:build, which installs Node.js dependencies using pnpm install in the web subproject.
The `web:build` job installs Node.js dependencies using:
pnpm install --frozen-lockfile
installs: 
- `web/package.json`
- `web/pnpm-lock.yaml`

_Relevant job: web:build_
### **Project ID:4**
https://gitlab.com/Isleward/isleward
Turned on instance runners for this project to get the pipeline going.
The repository contains multiple `package.json` files. However, the CI pipeline only installs dependencies in the following directories:
- `src/client`
- `src/server`

This is done through the commands: npm install
Other `package.json` files (e.g., in `src/rust-modules` and the project root) are not used in the CI pipeline and therefore were not considered for dependency installation analysis.

_relevant jobs: lint-client, lint-server_
### **Project ID:5**
https://gitlab.com/eneiluj/phonetrack-android
* Deleted "only: refs:" from .yml file to get all jobs running in one branch
* changed image: openjdk:17-jdk-buster to eclipse-temurin:17

Successful jobs:
- lintDebug
- assembleDevDebug
- debugTests

These jobs execute Gradle tasks which resolve and download project dependencies defined in the Gradle build files.
- 'fmd-server/.gitlab-ci.yml'
Two additional jobs (`assembleNormalRelease`, `assemblePlayRelease`) failed due to missing signing credentials required for release builds. 
These jobs do not introduce additional dependency installation and were therefore not considered relevant for dependency installation analysis.

_relevant jobs: lintDebug, assembleDevDebug, debugTests_
### **Project ID:6**
https://gitlab.com/eternaltwin/eternaltwin
Pipeline runs successfully without any changes.

Relevant dependency files
The CI pipeline installs JavaScript dependencies using Yarn workspaces.

The root package.json defines the workspaces:
The CodeQL job performs static security analysis of the codebase. It does not install dependencies beyond what is required for analysis and does not influence the build process or dependency resolution.
The release workflow performs packaging and signing of the final executable using `dotnet publish`. It also requires external credentials (e.g., signing tokens) that are not available in forks.
Additionally, the release job does not affect dependency installation because all dependencies are already restored during the build step.
- packages/*
- sdk/node/*

Relevant package.json locations:
* /package.json
* /packages/*/package.json
* /sdk/node/*/package.json

_relevant jobs: lint, test-rust, test-node, build_
### **Project ID:7**
https://github.com/seerge/g-helper
Build succeeds without any changes

The build workflow compiles the .NET solution located at:
app/GHelper.sln
This solution contains the main project:
app/GHelper.csproj

_relevant job: build_
### **Project ID:8**
https://github.com/Cysharp/UniTask
build-debug job runs without changes.

The relevant workflow for dependency installation is: .github/workflows/Build-Debug.yml

The workflow defines two jobs:
- build-dotnet
- build-unity
  The job build-unity is skipped in the executed pipeline because it requires Unity license secrets (UNITY_EMAIL, UNITY_PASSWORD, UNITY_SERIAL). 
  Therefore it does not execute in the CI run and is not relevant.

  
_relevant job: build-debug_
### **Project ID:9**
https://github.com/LuckyPennySoftware/AutoMapper
The project was successfully built and tested using GitHub Actions.

The relevant job is the `build` job in the CI workflow.
This job executes the script:
./Build.ps1
Inside this script the command `dotnet restore` is executed automatically, which installs all NuGet dependencies for the .NET projects.
The `build-windows` job fails during the Azure authentication step (`azure/login@v2`).  

_relevant job: build_
### **Project ID:11**
https://github.com/binary-husky/gpt_academic
Succesfully ran without any changes

relevant workflow file: .github/workflows/conda-pack-windows.yml

Only this workflow installs dependencies using:
pip install -r requirements.txt

/gpt_academic-master/docs/requirements.txt - exists in the repository but is never referenced in the CI workflow.

_relevant job: build_
### **Project ID:12**
https://github.com/xuxueli/xxl-job
Pipeline was successful without any changes

relevant workflow file: .github/workflows/java-ci.yml
The workflow installs dependencies using Maven:
mvn -B package --file pom.xml

The build starts with the root pom.xml and uses a Maven multi-module build.
Therefore multiple pom.xml files are used during the CI pipeline.

_relevant job: build_
### **Project ID:13**
https://github.com/public-apis/public-apis/fork
To ensure the CI pipeline runs successfully, three validation steps were commented out after the dependency installation step:
- `Validate Markdown format`
- `Checking if push changes are duplicated`
- `Validate pull request changes`
These steps only execute repository-specific validation scripts (`scripts/validate/*.py` and `scripts/github_pull_request.sh`) that check the formatting and structure of `README.md`. 
They do not influence dependency resolution or installation.

The dependency installation step:
python -m pip install -r scripts/requirements.txt
remains unchanged and executes as originally defined in the workflow.

_relevant jobs: Test of push & pull, Test of validate package_