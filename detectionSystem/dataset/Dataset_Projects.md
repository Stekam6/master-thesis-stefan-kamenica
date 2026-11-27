All test projects have been cloned into dedicated GitLab and GitHub repositories. Each project is maintained in its own branch, with the necessary pipeline modifications already applied.

GitLab Repository: https://gitlab.com/Stekam6/dataset-stefan-kamenica <br>
GitHub Repository: https://github.com/Stekam6/Dataset-Stefan-Kamenica

### **Project ID: CS1**

https://gitlab.com/Stekam6/dataset-stefan-kamenica/-/tree/pdftk-java <br>
Commit hash from which the sbom was created: 38fbcbe41b82b39e791f56a8b0744a55a4311080

<b>Changes applied to the pipeline: </b>
* Replaced the container image `openjdk:11` with `eclipse-temurin:11` in the `.ant-job` job because the original image was no longer available.
* Removed `only: tags` from the `.gradle-job` definition so that the `gradle` and `gradle-7.3` jobs are executed in every pipeline run.
* Added `- /root/.gradle/caches/`  and `- /root/.gradle/wrapper/` to artifacts in the gradle job.
* Created a new job `generating-sbom` which creates the sbom-output.json file.

These jobs build the project using Gradle and execute the commands:
Installs dependencies defined in `build.gradle` and `pom.xml` and performs the main build process of the project.

_Relevant jobs: gradle_

### **Project ID: CS2**

https://gitlab.com/Stekam6/dataset-stefan-kamenica/-/tree/fmd-server <br>
Commit hash from which the sbom was created: 695c362a7a3dda4bb44a6ae06ec5d476a580ca9a

<b>Changes applied to the pipeline: </b>
* Added `web/node_modules/` and `web/pnpm-lock.yaml` to the artifacts of the web:build job.
* Commented out `sonarcloud-check` and `docker-rebuild` jobs, as they are not relevant for this thesis and cause the pipeline to fail.
* Added generating-sbom job.

The only job that installs dependencies relevant for the dependency detector is web:build, which installs Node.js dependencies using pnpm install in the web subproject.
The `web:build` job installs Node.js dependencies using:
pnpm install --frozen-lockfile
installs: 
- `web/package.json`
- `web/pnpm-lock.yaml`

_Relevant job: web:build_
### **Project ID: CS3**
https://gitlab.com/Stekam6/dataset-stefan-kamenica/-/tree/isleward <br>
Commit hash from which the sbom was created: 1c0c41a6dc8692ba8e2bba612fce52c9ba5039e9

<b>Changes applied to the pipeline: </b>
* Deleted the `only: merge_requests, master` constraints from the lint-client and lint-server jobs.
* Added artifact paths: src/client/node_modules/ and src/client/package-lock.json to the `lint-client` job, and src/server/node_modules/ and src/server/package-lock.json to the `lint-server` job.
* Commented out `audit` job, as it is not relevant for this thesis and causes the pipeline to fail.
* Added generating-sbom job. (Specification: needed `SYFT_JAVASCRIPT_INCLUDE_DEV_DEPENDENCIES=true` to target and retrieve all devDependencies used)

The repository contains multiple `package.json` files installed in the `lint-client` and `lint-server` jobs.

_relevant jobs: lint-client, lint-server_
### **Project ID: CS4**
https://gitlab.com/Stekam6/dataset-stefan-kamenica/-/tree/phonetrack-android <br>
Commit hash from which the sbom was created: bd42a2cc11c640c343323b73b9c74db2cdbac1e8

<b>Changes applied to the pipeline: </b>
* Commented out 'only: refs:' from the .yml file to get all jobs running in one branch
* Changed image: openjdk:17-jdk-buster to eclipse-temurin:17
* Commented out `assembleNormalRelease` and `assemblePlayRelease` jobs due to missing signing credentials
* Added build artifacts paths: app/build/ and .gradle-cache/ to `assembleDevDebug` job to allow for dependency analysis
* Added cp -r ~/.gradle .gradle-cache to `assembleDevDebug` job script
* Added generating-sbom job

Only the assembleDevDebug artifacts are needed for the SBOM job, because assembleDevDebug already resolves and produces the full build output (APK, app/build/, Gradle cache) that Syft scans, 
while lintDebug and debugTests rely on the same declared dependencies and contribute no additional components that Syft could detect.

Two additional jobs (`assembleNormalRelease`, `assemblePlayRelease`) failed due to missing signing credentials required for release builds. 
These jobs do not introduce additional dependency installation and were therefore not considered relevant for dependency installation analysis.
Therefore, they are commented out.

_relevant jobs: assembleDevDebug_
### **Project ID: CS5**
https://gitlab.com/Stekam6/dataset-stefan-kamenica/-/tree/eternaltwin <br>
Commit hash from which the sbom was created: f51a9e8206cfb767c3d967720597ae0ad308204b

<b>Changes applied to the pipeline: </b>
* Added artifact paths to `build` job:
    - .yarn/cache/
    - .yarn/install-state.gz  
    - .yarnrc.yml
    - yarn.lock 
    - .pnp.cjs
* Commented out all jobs except build due to performance reasons, as the other jobs are not relevant for this thesis, the explanation is below.
* Added generating-sbom job. (Specification: needed `SYFT_JAVASCRIPT_INCLUDE_DEV_DEPENDENCIES=true` to target and retrieve all devDependencies used)


Relevant dependency files:
Only the build job is required because it is the single job that runs yarn install --immutable and exposes the resulting Node/Yarn-PnP state (yarn.lock, .pnp.cjs, .yarn/cache/, .yarnrc.yml) as artifacts, 
which covers all package.json workspaces in the repository. `package.json` is the only build-file type relevant to this project given the detector's supported BuildFileType set. 
All other jobs either install the same Node dependencies (lint, test-rust, test-node) or belong to unsupported ecosystems (Rust, Ruby, PHP, Kotlin/KTS) and therefore contribute nothing additional that the detector could analyze.

_relevant jobs: build_
### **Project ID: CS6**
https://github.com/Stekam6/Dataset-Stefan-Kamenica/tree/g-helper <br>
Commit hash from which the sbom was created: 78dd9476a2dbf86d701b903fcdb2b0cec00f6710

<b>Changes applied to the pipeline: </b>
* Renamed the relevant workflow file `release.yml` to `g-helper-release.yml` to match the exact filename of the stub in the `main` branch, so that GitHub recognizes them as the same workflow
and the `Run workflow` button triggers the real pipeline in the project branch.
* Changed "on release" to "on push" [g-helper]
* Commented out the signing, ZIP, release upload and attestation steps in the `release` job, as they are not relevant for this thesis
* Changed PublishSingleFile to false in the `publish` step, otherwise all dependencies are bundled into a single executable making them invisible to Syft.
* Renamed the upload step `Upload unsigned EXE` to `Upload publish output` and changed it to upload the complete publish directory instead of only `GHelper.exe`, i.e. the compiled application output (including all built dependencies) as an artifact.
* Added `generating-sbom` job


_relevant workflow file: g-helper-release.yml_
### **Project ID: CS7**
https://github.com/Stekam6/Dataset-Stefan-Kamenica/tree/UniTask <br>
Commit hash from which the sbom was created: c86d310806e9986c95862f2a9d20214c8501af18

<b>Changes applied to the pipeline: </b>
* Renamed the workflow file `build-debug.yaml` to `unitask-build-debug.yaml` to match the exact filename of the stub in the `main` branch, so that GitHub recognizes them as the same workflow
and the `Run workflow` button triggers the real pipeline in the project branch.
* Added workflow_dispatch to trigger the pipeline manually, changed on: push: to the `UniTask` branch
* Added a step `Stage NuGet cache for SBOM scan` in the build-dotnet job that copies ~/.nuget/packages into the uploaded publish artifact, otherwise Syft would not be able to find any installed NuGet version.
* Added `Upload publish output` step
* Commented out the test step in the `build-dotnet` job and the whole `build-unity` job, as it throws errors and is not relevant for this thesis
* Added `generating-sbom` job
  
_relevant workflow file: unitask-build-debug.yaml_
### **Project ID: CS8**
https://github.com/Stekam6/Dataset-Stefan-Kamenica/tree/AutoMapper <br>
Commit hash from which the sbom was created: 39b714456f8497e1bf03c05ec9e2e3ade49c744f

<b>Changes applied to the pipeline: </b>
* Renamed the workflow file `ci.yml` to `AutoMapper-ci.yml` to match the exact filename of the stub in the `main` branch, so that GitHub recognizes them as the same workflow
  and the `Run workflow` button triggers the real pipeline in the project branch.
* Added a step `Stage NuGet cache for SBOM scan` in the build job that copies ~/.nuget/packages into the uploaded publish artifact, otherwise Syft would not be able to find any installed NuGet version.
* Added `Upload publish output` step
* Commented out the `Report Test Results` step and the `build-windows` job, as they are not relevant for this thesis and caused the pipeline to fail.
* Added `generating-sbom` job

_relevant workflow file: AutoMapper-ci.yml_
### **Project ID: CS9**
https://github.com/Stekam6/Dataset-Stefan-Kamenica/tree/gpt-academic <br>
Commit hash from which the sbom was created: 647eb3ed2525c04adf1a20e955506709168f7c79

<b>Changes applied to the pipeline: </b>

* Renamed the workflow file `conda-pack-windows.yml` to `gpt-academic-conda-pack-windows.yml` (workflow name: `gpt-academic-Create Conda Environment Package`) to match the exact filename of the stub in the `main` branch, so that GitHub recognizes them as the same workflow
  and the `Run workflow` button triggers the real pipeline in the project branch.
* Changed conda pack command in `Pack conda environment` to conda-pack, as conda pack threw an error
* Changed the `Create workspace zip` step so that the workspace only contains `gpt.tar.gz`: removed the command that copied the whole repository into the workspace and commented out Remove-Item
* Added `generating-sbom` job, which unpacks the packed Conda environment (`gpt.tar.gz`) from the build job in the step `Unpack conda environment`, so that Syft can detect the installed Python packages.

_relevant workflow file: gpt-academic-conda-pack-windows.yml_
### **Project ID: CS10**
https://github.com/Stekam6/Dataset-Stefan-Kamenica/tree/xxl-job <br>
Commit hash from which the sbom was created: 9a350543fee89bf21124f95e076a921911660408

<b>Changes applied to the pipeline: </b>

* Renamed the workflow file `maven.yml` to `xxl-job-maven.yml` to match the exact filename of the stub in the `main` branch, so that GitHub recognizes them as the same workflow
  and the `Run workflow` button triggers the real pipeline in the project branch.
* Added the `workflow_dispatch` trigger to run the pipeline manually.
* Tweaked `Build with Maven` step (`mvn -B install -DskipTests -Dgpg.skip=true`) to perform a full dependency resolution and local installation while skipping tests and GPG signing. This ensures that all project dependencies are downloaded and available for SBOM generation.
* Added `Export resolved dependencies` step, which exports the resolved dependency JARs of each module using `mvn -B dependency:copy-dependencies`.
* Added `Collect deps into one folder` step, which consolidates all resolved dependencies into a single directory.
* Added `Upload dependencies artifact` step
* Added `generating-sbom` job

_relevant workflow file: xxl-job-maven.yml_
### **Project ID: CS11**
https://github.com/Stekam6/Dataset-Stefan-Kamenica/tree/public-apis <br>
Commit hash from which the sbom was created: c3f80cc6534ab959f15b08912280bca3f4d0eb63

<b>Changes applied to the pipeline: </b>

* Renamed the workflow file `test_of_push_and_pull.yml` to `public-apis-test_of_push_and_pull.yml` (workflow name: `public-apis-Tests of push & pull`) to match the exact filename of the stub in the `main` branch, so that GitHub recognizes them as the same workflow
  and the `Run workflow` button triggers the real pipeline in the project branch.
* Modified `Install dependencies` step to install the Python dependencies into a local virtual environment (venv) instead of the runner's global Python environment. By doing so, all installed packages are stored inside the project directory and can be reliably included in the sbom-output file.
* Commented out unnecessary steps, as they are not relevant for this thesis and cause the pipeline to fail.
* Added upload artifact step to the `tests` job to upload the virtual environment (`venv`) as an artifact.
* Added the `workflow_dispatch` trigger to run the pipeline manually.
* Added `generating-sbom` job


_relevant workflow file: public-apis-test_of_push_and_pull.yml_