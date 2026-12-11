# History analysis workflow

Build the standalone JAR from the project root. Then install the workflow dependencies and run the entry point from the same directory you use for your analysis data.

```sh
python -m pip install -r analysis/workflow-requirements.txt
python analysis/test_smell_analysis.py
```

The commands above assume the checkout or extracted ZIP is your working directory. Set `TEST_EXECUTIONS_TO_ANALYZE` to a CSV with the header `Test_Name,Commit,Test_Version`. Additional columns are allowed. Each row selects a test in the supplied Git commit and supplies its version label. The workflow analyzes each unique test name, version and commit once. It records missing or ambiguous test names in `failed_tests.csv`.

Copy [.env.example](.env.example) to `analysis/.env` for a new setup and set `IKORA_REPO_PATH`, `IKORA_BRANCH`, and `TEST_EXECUTIONS_TO_ANALYZE`. `IKORA_BRANCH` supplies the dependency inventory's history reference. Existing `.env` files at the project root still work. If both exist, the copy in `analysis/` takes precedence. Shell exports take precedence over file values.

Relative paths for the execution CSV, Robot globals and fallback dependency inventories look in `analysis/` first, then at the project root. Commit dependency manifests are relative to the analyzed repository's root. The JAR defaults to `target/ikora-smells-0.1.20-SNAPSHOT-all.jar` at the project root. A relative `IKORA_JAR_PATH` also starts there.

Use Linux Java and Python when running under WSL.

If a long run prints an incorrect Java version alongside a different `jspawnhelper` version, restart the workflow so its JVM and the on-disk helper come from the same Java build. An in-place JDK update during a run can cause this mismatch. [OpenJDK's version check](https://github.com/openjdk/jdk/blob/master/src/java.base/unix/native/jspawnhelper/jspawnhelper.c)

Resume from the same working directory to reuse completed results by test name, version and commit. Checkpoints, logs and result CSVs are written in that directory. Aggregate CSVs are written under `../../data/`. Ordinary missing modules and other import errors remain library diagnostics. A persistent subprocess outage goes to `failed_tests.csv`.

### Commit deadlines

`IKORA_COMMIT_TIMEOUT_SECONDS` defaults to `0`, which allows a commit to run until it completes. Existing configurations with a positive value set an optional wall-clock limit for the entire commit, including checkout and dependency preparation. A selection that hits an explicit deadline remains pending on the next run.

Open `test_smells_logs/<commit>.log` to see the last recorded phase. The smell and size phases include the test's file and name. The commit deadline is independent of the Java dynamic-call work budget.

### Dynamic-call work budget diagnostics

`IKORA_ANALYSIS_WORK_BUDGET` defaults to 100,000 work units. Import discovery, smell detection, and size collection each start a test context with the configured allowance. Within that context, nested calls, control flow, import replay, and unknown-effect replay draw on the same allowance. Java accepts the requested positive value directly.

Each test's `analysis_work` in the unresolved report records the requested, initial, and effective budget, charged units by phase, and the stop reason for size collection. A budget-exhausted call uses the `analysis_limit` resolution reason and the `budget_exhausted` origin. When a call already has a runtime-input origin, the budget trace supplies additional context. The `dynamic_chain` includes enclosing invocations, control blocks, the top five source sites by spend, and up to eight recent charges. Each top site has its total work, share, charge count, and spend by phase.

Java emits `Ikora analysis progress` records to standard error every 10 seconds during import discovery, smell detection, and size collection. Each pass also emits an `end` record with elapsed time, the remaining allowance, total charges by phase, and the number of memoized statement entries across invocation and iteration states. Use the JVM property `ikora.analysis.progressSeconds` to change the interval. These records measure analysis time. The commit deadline above governs the optional workflow timeout.

Replay stores an entry snapshot for each eligible statement in a particular invocation or loop iteration. Read-only helper effects can also be reused across tests in the same build when their input and keyword selection are proven safe. `replay_cache_hits` counts entry lookups that reused a snapshot. `reused_work` reports known skipped charges, including `helper_reused_work` from cached traversals and one fixed charge per effect-summary hit. `Size_Unresolved_Calls_Budget_Exhausted` counts budget-caused calls separately.

Static resource walks track visited files. Reentrant value and import queries use an active-query guard, and keyword invocation modelling has a depth bound of 128. Concrete nested list loops share an exact-row model bound of 1,024. Specialized models, such as speculative branch alternatives and scoped-effect proofs, use smaller bounds and can fall back to conservative results. These model bounds are separate from charged work. Library metadata discovery runs in a separate Python process and reports process failures and timeouts in the library metadata diagnostics.

To rank budget exhaustion across a run, use the standalone summarizer:

```sh
python analysis/summarize_budget_exhaustion.py test_smells_logs
```

It writes `budget-exhaustion-summary.json` in the report directory. Use `--output` to choose another path. The summary ranks depletion locations, the phases that depleted the budget, all phases that consumed work in affected tests, and the unresolved call locations. Each entry counts a test record at most once even if multiple calls carry the same trace. The same test analyzed at different commits counts separately. Older records without depletion locations still count as affected and are identified in `affected_tests_without_depletion_site`.

### Unresolved calls across commits

```sh
python analysis/summarize_unresolved_calls.py test_smells_logs
```

The script writes `unresolved-call-summary.json` in the report directory. Use `--output` to choose another path. It reads the per-commit `.unresolved.json` files and ranks reasons, dynamic origins, keyword text, and source locations by affected test records. It also gives counts per report. Each call row counts once toward the call total. A test record counts once per ranking entry, and the same test analyzed at different commits counts separately. Reports can include partial analysis results. The summary describes the analyzer's unresolved calls.

### Keyword classification coverage

The CSV columns `Classification_Resolved_Library_Call_Sites` and `Classification_Unknown_Library_Call_Sites` count distinct source locations per analyzed test, including calls inside reachable Robot user keywords and effective test fixtures. The counts come from the size traversal, which excludes suite fixtures and Python keyword bodies. A resolved site is counted as `UNKNOWN` if any selected library definition at that site has that type. Repeated loop iterations count once at the same location.

The per-commit `.classification-coverage.json` report lists each test's coverage by library, the affected keyword names and the source locations. Library summaries count test-site occurrences, so a call site reached by two tests contributes once to each test. Repository-local library paths are relative to the snapshot. Classification coverage is separate from the unresolved-call counts and does not change any smell score.

Blank CSV coverage fields and an `unavailable` report status indicate that coverage could not be collected, including with an older JAR. Previously completed CSV rows are reused on resume. Run with a fresh results directory to measure coverage for those tests.

### Reviewed classifications for private libraries

Place one `<library_name>-catalog.json` file per library in a `library-catalogs` directory. The workflow looks beside `analysis/.env` and then at the repository root. Set `IKORA_LIBRARY_CATALOGS_DIR` to an absolute path or a path relative to the workflow to choose another directory.

To create editable catalogs from completed analysis runs, use the standalone generator:

```sh
python analysis/generate_library_catalogs.py test_smells_logs
```

It reads the per-commit classification coverage reports, adds resolved `UNKNOWN` keywords to `analysis/library-catalogs/`, and preserves existing types. If the workflow uses a different catalog directory, pass it with `--output-dir`. Edit the `UNKNOWN` entries to supply the reviewed types.

The generator also writes `unknown-keyword-summary.json` in the output directory. It ranks the reported library keywords by affected tests, then by call sites. A location shared by several tests counts once per commit. The same location in another commit counts again. Tests are counted by commit, source, name and version. The `catalog_type` field shows any edits already made to the catalog, and null counts indicate that a source report lacks per-test call details.

For example, `DeviceLibrary-catalog.json` could contain:

```json
{
  "library": "company.devices.DeviceLibrary",
  "keywords": {
    "Verify Device State": "ASSERTION",
    "Wait For Device": "SYNCHRONIZATION"
  }
}
```

The `library` field identifies the import. Use the library identifier from the classification coverage report. For Python module or class imports, use the exact dotted name, including case. For files inside the snapshot, use the repository-relative path with forward slashes, such as `keywords/LocalChecks.py`. For files outside the snapshot, use the resolved absolute path. Aliases do not affect the lookup. Keyword matching follows Robot's case, space and underscore normalization. Types are the uppercase names in Ikora's [keyword type enum](../src/main/java/lu/uni/serval/ikora/core/model/Keyword.java), such as `ASSERTION`, `CONFIGURATION`, `SYNCHRONIZATION` and `LOG`.

Ikora applies reviewed types to keywords that automatic Libdoc discovery actually finds, including cached Libdoc results. Libdoc still determines keyword names, signatures and visibility. Entries absent from the discovered API have no effect. The per-commit `.libraries.json` report records each reviewed catalog's SHA-256 and the reviewed keyword names matched for each import.

The JAR stores its bundled signature catalogs under `library-catalogs/`. Those use the existing full-metadata format. Explicit profiles supplied through `IKORA_LIBRARY_METADATA` follow their existing behavior, and previous bundled profile paths still work.

Use a fresh results directory when changing the reviewed classifications so the workflow recomputes previously completed CSV rows. The reviewed catalogs stay external to the release archive.

Historical dependency resolution prefers compatible dated wheels. For an unpinned requirement this can select an older release that has a wheel. Source builds are enabled for projects that need them to satisfy the dependency graph. If pip reports a conflict, the resolver may retry with an implicated, unhashed fallback-inventory pin relaxed. The environment report records the change under `inventoryApproximations`. Commit requirements, commit constraints and the artifact cutoff still apply.

During source resolution, the resolver starts with a short list of recent compatible wheels and sources for each project. Explicit pins are included in the first pass. On a dependency conflict, it can reopen older candidates for the projects pip names and then search the full dated index. `candidateSearch` records the successful search. `resolverPipVersion` records the pip from the selected measurement interpreter. With pip 23.2.1 or newer, pip can check verified wheel metadata before downloading the full wheel. A missing metadata file or transient network failure can fall back to the hash-verified wheel. Older pip releases read metadata from the wheel to avoid rejecting valid names that differ in capitalization or punctuation. Selected artifacts still require date and hash verification.

Dependency preparation uses only the executables listed in `IKORA_DEPENDENCY_PYTHONS`. Separate entries with `:` in WSL or `;` in Windows. Relative executable paths start in the workflow's launch directory. If the setting is empty or absent, only the `python` command on `PATH` is used. `interpreterSelection.unavailable` lists configured candidates whose capability checks failed, and `interpreterSelection.attempts` records the candidates pip tried.

If pip exhausts its resolver search, the workflow records `resolution_too_deep` and retries with fewer recent candidates while keeping commit pins and the historical cutoff. This retry can reopen older candidates too. Bounds from pip's conflict report are used to add candidates, and a successful plan reports matching bounds under `candidateHints`. The environment report also records `dependencyPreparationSeconds`, `archivePreparationSeconds`, `resolutionSeconds`, `sourceBuildSeconds`, and `environmentInstallSeconds` when those phases run. `resolutionPerformed` and `installationPerformed` distinguish new work from reuse.

If an inferred archive library has no upload before the commit cutoff, the workflow uses the oldest available archive and records `selectionPolicy: oldest_available_fallback` and `historicalApproximation: true`. The reconstructed keyword API for that library can differ from the API available at the commit.

For archive versions pinned in a commit, the default `IKORA_PINNED_ARCHIVE_POLICY=strict` requires the artifact to be available by the commit cutoff. If Artifactory shows a later upload and you accept a historical approximation, set `IKORA_PINNED_ARCHIVE_POLICY=allow_post_commit` in `analysis/.env` or the workflow environment. This permits downloading the exact pinned archive and still requires timestamp metadata and SHA-256 verification. The dependency report records `selectionPolicy: commit_pin_post_cutoff`, the reported upload time, the commit cutoff, and `historicalApproximation: true`.

For a dependency failure, `resolverSha256` in the commit's `.environment.json` identifies the resolver that ran. Compare it with `sha256sum analysis/ikora_dependencies/environment.py` in WSL. `sourceProjects` lists the packages for which the index serves source archives. Check `resolutionFailure.candidateCounts` and `installationLog` to distinguish filtered candidates from a build error.

On a timeout, the `.environment.json` report records the active phase as `stage`. `timeoutKind: preparation_deadline` means the overall preparation budget expired. `resolutionFailure.reason: command_timeout` means the pip subprocess hit its per-command budget. `pipProgress` records the last recognized action in that attempt without package names or paths. `commandOutputBytes` and `totalProjectRequests` distinguish a silent command from one that reached the index or printed other messages. `sourceProjectCount` and `inFlightRequests` show how many projects were enabled for source builds and whether the proxy was still serving metadata or artifacts. The full pip log is at `installationLog`. A `network_timeout` or a timeout under `indexErrors` identifies a separate connection or cache-lock problem.

Native source builds use the selected Python's headers and the host's compiler and libraries. If a `psycopg2` build reports missing `pg_config` on Ubuntu, install `build-essential` and `libpq-dev`, then check `pg_config --version`. The Python headers must match the selected interpreter. [Psycopg build prerequisites](https://www.psycopg.org/docs/install.html#build-prerequisites)

### Cache capacity and free disk space

`IKORA_DEPENDENCY_CACHE_MAX_SIZE` is a shared soft limit for indexed Python environments, extracted archive trees, and the repository installer's cached outputs and library directories. It defaults to 8 GiB. Ikora evicts the least recently used idle entries and reclaims abandoned work directories. It keeps entries in use, original hash-verified wheels and archives, exact dependency locks, and analysis results. The total on-disk footprint can exceed the soft limit.

The workflow checks free space on the cache and results volumes and, in WSL, on the host drive. It attempts additional cache reclamation when the low-space volume contains the dependency cache. A WSL cache on the Linux filesystem can occupy space inside a Windows virtual disk, and deleting Linux files may not immediately lower that disk's allocation on Windows. The error identifies the volume and the configured cache location when they differ. `IKORA_WSL_HOST_DISK_PATH` selects the drive backing the WSL virtual disk when it differs from `/mnt/c`. Restart all Ikora workers when upgrading so every cache user uses the same lease protocol.
