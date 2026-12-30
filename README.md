# Detection System

The detectionSystem/ module is the implementation of the detection system, it bundles three executables:

| Phase | Main class | Purpose                                                                                                                                                                                                                                                                        |
|---|---|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Static detector | `staticDetection.Main` | Parses the build or CI files of each test project and classifies every declared dependency as `pinned`, `fuzzy` or `unknown`.                                                                                                                                                  |
| Dynamic detector | `dynamicDetection.DetectorLauncher` (with `--mode=full` or `--mode=light`) | Checks the declared dependencies against the SBOM produced by Syft in a real CI/CD pipeline run. Two approaches: `full` (Hybrid, also consults the parsers of static detector) and `light` (text-only, no static fallback).                                                    |
| Evaluation | `evaluation.EvaluationMain` | Calls only the Evaluation process. Compares detector output against per-project `ground-truth.csv` files and reports `TP / FP / TN / FN / UNKNOWN / UNKNOWN_PINNED / GROUND_TRUTH`, plus precision, recall, F1, accuracy, strict accuracy and coverage. A second report restricted to the ground-truth dependencies (detector results without a ground-truth counterpart left out) is written as `evaluation-results-<type>-ground-truth-only.csv`. Runs also automatically after each detector, but can be run on its own. |

## How to Run (Docker - recommended)

### Prerequisites

- Docker Desktop (or any Docker engine) running locally.
- Working directory: `detectionSystem/` (where `docker-compose.yml` lives).

### One-time build

```powershell
cd detectionSystem
docker compose build
```

This builds a single image `thesis/detection-system:latest`. Future runs re-use it.


### Set up permissions (only for Linux/MacOS/WSL)

`echo "DOCKER_UID=$(id -u)" > .env`

`echo "DOCKER_GID=$(id -g)" >> .env`

### Running a detector

Every service is invoked with `docker compose run <service> [args]`. The
arguments after the service name are forwarded as CLI arguments to the
corresponding Java main.
`--verbose` can be used to print more details to the detection summary output.

```powershell
# Static detector
docker compose run static-detector
docker compose run static-detector --cache-mode=lookup    #default if no arg
docker compose run static-detector --cache-mode=record --verbose
docker compose run static-detector --cache-mode=off
E.g with --rm:
docker compose run --rm static-detector --cache-mode=off


# Dynamic detector — Hybrid (full)
docker compose run dynamic-detector
docker compose run dynamic-detector --mode=full       #default if no arg
docker compose run dynamic-detector --mode=full  --verbose

# Dynamic detector — Light
docker compose run dynamic-detector --mode=light
docker compose run dynamic-detector --mode=light --verbose

# Re-run evaluation only (without re-running a detector)
docker compose run evaluation static    # default if no arg
docker compose run evaluation full
docker compose run evaluation light
```

### What you get on the host

After a run, the bind-mounted host folders contain the following artefacts:

| Service | Files written under `results/` |
|---|---|
| `static-detector` | `static-detection-results.{xlsx,csv}`, `evaluation-results-static.{xlsx,csv}`, `evaluation-results-static-ground-truth-only.csv` |
| `dynamic-detector --mode=full` | `dynamic-detection-results.{xlsx,csv}`, `evaluation-results-full.{xlsx,csv}`, `evaluation-results-full-ground-truth-only.csv` |
| `dynamic-detector --mode=light` | `light-dynamic-detection-results.{xlsx,csv}`, `evaluation-results-light.{xlsx,csv}`, `evaluation-results-light-ground-truth-only.csv` |
| `evaluation <type>` | `evaluation-results-<type>.{xlsx,csv}`, `evaluation-results-<type>-ground-truth-only.csv` (re-reads the matching detector CSV) |

The classification cache shared by all static-detector runs lives in
`cache/dependency-classification-cache.json` and is read & written depending
on `--cache-mode` (see Options below).

---

## How to Run (Local / Maven, Windows PowerShell - not recommended)

### Prerequisites

- Java 21 installed and on `PATH`.
- Maven installed (or use the `mvnw` wrapper).
- Syft installed (check [documentation](https://github.com/anchore/syft))
- Working directory: `detectionSystem/`.

### Step 1 – Build (Fat-JAR)

```powershell
cd detectionSystem
mvn package -DskipTests
```

This produces `target/detectionSystem-1.0-SNAPSHOT-all.jar` (Shade-JAR with all dependencies).

### Step 2 – Run the Static Detector

```powershell
# Default (cache lookup only)
java -cp target\detectionSystem-1.0-SNAPSHOT-all.jar staticDetection.Main --cache-mode=lookup
java -cp target/detectionSystem-1.0-SNAPSHOT-all.jar staticDetection.Main --cache-mode=lookup

# With verbose output and cache recording
java -cp target\detectionSystem-1.0-SNAPSHOT-all.jar staticDetection.Main --cache-mode=record --verbose
java -cp target/detectionSystem-1.0-SNAPSHOT-all.jar staticDetection.Main --cache-mode=record --verbose
```

### Step 3 – Run the Dynamic Detector

```powershell
# Hybrid (full) – default
java -cp target\detectionSystem-1.0-SNAPSHOT-all.jar dynamicDetection.DetectorLauncher --mode=full
java -cp target/detectionSystem-1.0-SNAPSHOT-all.jar dynamicDetection.DetectorLauncher --mode=full


# Light
java -cp target\detectionSystem-1.0-SNAPSHOT-all.jar dynamicDetection.DetectorLauncher --mode=light
java -cp target/detectionSystem-1.0-SNAPSHOT-all.jar dynamicDetection.DetectorLauncher --mode=light

```

### Step 4 – Run Evaluation standalone

```powershell
java -cp target\detectionSystem-1.0-SNAPSHOT-all.jar evaluation.EvaluationMain static
java -cp target\detectionSystem-1.0-SNAPSHOT-all.jar evaluation.EvaluationMain full
java -cp target\detectionSystem-1.0-SNAPSHOT-all.jar evaluation.EvaluationMain light

java -cp target/detectionSystem-1.0-SNAPSHOT-all.jar evaluation.EvaluationMain static
java -cp target/detectionSystem-1.0-SNAPSHOT-all.jar evaluation.EvaluationMain full
java -cp target/detectionSystem-1.0-SNAPSHOT-all.jar evaluation.EvaluationMain light
```

### Notes for local runs

- **Dataset path**: The detectors look for `dataset/` relative to the working directory. Starting from `detectionSystem/` is correct.
- **Results path**: Outputs are written to `results/` relative to the working directory.
- **Cache**: `cache\dependency-classification-cache.json` or `cache/dependency-classification-cache.json` is read/written relative to the working directory.


---

## Options per service

The same convention is used everywhere: **CLI flag > environment variable >
code default**. CLI uses the `--flag=value` form.

### `static-detector` — `staticDetection.Main`

| CLI flag | Env var | Values | Default | Effect |
|---|---|---|---|---|
| `--cache-mode=<mode>` | `CACHE_MODE` | `lookup`, `record`, `off` | `lookup` | Cache behaviour for the classifier. `lookup` reads only (cache miss → `N/A`). In this mode, every miss is reported on STDERR with project context (`[CACHE-MISS][project=...]`), and a final `[CACHE LOOKUP REPORT]` summary lists all misses grouped per project — re-run with `--cache-mode=record` to refresh the cache file. `record` reads and writes (cache miss → live API + cache update). `off` bypasses the cache entirely. |
| `--cache-file=<path>` | `CACHE_FILE` | any path | `cache/dependency-classification-cache.json` (relative to the working directory, i.e. `/app/cache/...` in the container) | Explicit path to the JSON cache file. |
| `--verbose` / `-v` | — | flag | `false` | Prints per-project summary details. Note: the deeper debug logging blocks in `Main.java` are commented out by default. |

### `dynamic-detector` — `dynamicDetection.DetectorLauncher`

The launcher dispatches to either the Hybrid runner or the Light runner. Per default the hybrid ("full") detector is invoked.

| CLI flag | Env var | Values | Default | Effect                                                                                                                                                                                                                     |
|---|---|---|---|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `--mode=<full\|light>` | `DETECTOR_MODE` | `full`, `dynamic` (alias of `full`), `light` | `full` | Selects the detector mode. Recognised at any position in the argument list. Strict syntax: `--mode=...` with `=`                                                                           |
| `--verbose` / `-v` | — | flag | `false` | Prints per-project summary details.                                                                                                                                                                                        |
| positional dataset path | `DATASET_DIR` | any path | `dataset` | The first non-flag argument overrides the dataset root. ENV `DATASET_DIR` is used when no positional argument is given. In Docker, the compose file already sets the dataset mount at `/data`. |

### `evaluation` — `evaluation.EvaluationMain`

| CLI argument | Env var | Values | Default | Effect                                                                                                                                                                                                    |
|---|---|---|---|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `args[0]` | — | `static`, `full`, `light` | `static` | Which detector's CSV to re-evaluate, per default the static is called. Reads the corresponding `*-detection-results.csv` from `RESULTS_DIR` and writes `evaluation-results-<type>.{csv,xlsx}` and `evaluation-results-<type>-ground-truth-only.csv` next to it. |

Standalone use requires that the matching `*-detection-results.csv` already
exists in `RESULTS_DIR`. Otherwise the run prints a notice and exits without
writing anything.

### Environment defaults (set by the Docker image / compose file)

These apply to every service and are independent of the detector type:

| Env var | Set in | Effect |
|---|---|---|
| `DATASET_DIR` | `Dockerfile` → `/data` | Where the detectors look for test projects. |
| `RESULTS_DIR` | `Dockerfile` → `/results` | Where every detector + the evaluation write their outputs.|
| `CACHE_FILE` / cache path | code default `cache/dependency-classification-cache.json`, mount target `/app/cache` | The compose mount `./cache:/app/cache` keeps host and container pointing at the same file. |

---

## Dataset and ground truth

The detection system reads all test projects from the `dataset/` folder
(mounted as `/data` in Docker). For everything related to:

- how a test project must be laid out
- the required SBOM format and how to generate it in a CI/CD pipeline
- how to add new test projects to the dataset
- the `ground-truth.csv` format and how the automatic evaluation derives
  its metrics

see [`dataset/Dataset_README.md`](detectionSystem/dataset/Dataset_README.md).

---

## Cache (`cache/dependency-classification-cache.json`)

- Single physical file shared by the local JVM run and every Docker run.
- `static-detector --cache-mode=record` populates / updates it on cache misses.
- `static-detector --cache-mode=lookup` (default) only reads it; misses return
  `N/A` instead of triggering live API calls.
- `static-detector --cache-mode=off` ignores it completely, running always live API calls.
- Loading order in `JsonFileCache` is: explicit `--cache-file=` /
  `CACHE_FILE` → `cache/dependency-classification-cache.json` relative to the
  working directory → empty cache (file is created on first `flush`).

For a clean run:
- delete the file and use `--cache-mode=record` to re-populate it from scratch.
- or use `--cache-mode=off`.

---

## LaTeX tables

`evaluation.LatexTableMain` generates the result tables of the thesis from the evaluation CSVs in `results/` and writes them to `formatted table/`. It is not part of the Docker services; run it from `detectionSystem/` after building the Fat-JAR (see Step 1 above):

```powershell
java -cp target\detectionSystem-1.0-SNAPSHOT-all.jar evaluation.LatexTableMain
```

| File | Thesis table |
|---|---|
| `detector-comparison-metrics.tex` | Table 6.4: aggregated metrics per detector |
| `detector-comparison-projects.tex` | Table 6.5: per-project metrics per detector, including the median row |
| `detector-comparison-baseline-vassallo.tex` | Table 6.6: comparison with the tool of Vassallo et al. |

The baseline table additionally reads `formatted table/evaluation_metrics.csv`, which contains the evaluation results of the tool of Vassallo et al. produced in the baseline repository (https://github.com/Stekam6/stefan-kamenica-baseline-comparison).

Note: The generator evaluates the detectors on all ground-truth entries of each project. In the thesis, the baseline comparison for CS1 (pdftk-master) is restricted to the four declarations in `pom.xml`, since the tool of Vassallo et al. does not support `build.gradle`. Without the two `build.gradle` declarations, all three detectors achieve TP 0, FP 0, FN 0, TN 4 on CS1.

---
