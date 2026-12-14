# Validation of Ikora Smells

## Scope and method

We ran upstream Ikora and the updated detector on snapshots from all 20 public
repositories in the replication package. We used one snapshot per repository.
Each Git commit date matches the last date in its published project data. The
BGL industrial archive contains results and does not provide test source.
[Replication package](https://github.com/kabinja/suit-smells-replication-package/tree/192dfe2544f02c8220f8d2a3861dc6e1a86b6cb4) · [Snapshot list](validation/replication/projects.json)

Both detectors used their default settings and all 19 smell checks. We used
JDK 25.0.2, Python 3.12.10, and Robot Framework 7.5.1. The Python environment contained no
additional Robot Framework libraries. We parsed the tests without executing them.
The [saved upstream results](validation/replication/baseline.json.gz) use Ikora
Core 0.1.20. The [saved comparison](validation/replication/reference-comparison.json.gz)
also identifies the updated JAR by its SHA-256 hash.
[Upstream revision](https://github.com/serval-uni-lu/ikora-smells/commit/702fa0cb732391944c685eb52205b9a29def3513)

We matched tests by suite path and name. For repeated names in one suite, we
also used the declaration line. We compared the count, the density, and the
source ranges for each smell in each shared test.

## Results

The updated detector found all 2,601 Robot Framework declarations (100.00%).
In the metric comparison, upstream found 2,555 of 2,577 declarations (99.15%).
The updated detector found the other 22 (0.85%). The 24 declarations in the
excluded Innovation Funding Service suite did not contribute to the comparison.

| Result | All shared tests | Zero unresolved calls upstream |
| --- | ---: | ---: |
| Shared tests | 2,555 | 311 |
| Tests with a difference | 1,848 (72.33%) | 212 (68.17%) |
| Test and smell pairs | 48,545 | 5,909 |
| Exact matches | 40,000 (82.40%) | 5,527 (93.54%) |
| All differences | 8,545 (17.60%) | 382 (6.46%) |
| Count changed | 6,009 (12.38%) | 317 (5.36%) |
| Candidates changed | 2,155 (4.44%) | 53 (0.90%) |
| Only location changed | 381 (0.78%) | 12 (0.20%) |

Each percentage uses the test count or pair count in its column. Each changed
pair appears once. If the count is equal, a different density is a candidate
change. A location change keeps the count and density equal.
The zero-unresolved group uses the calls present in the upstream model.
[Results by repository](validation/replication/project-results.csv) · [Results by smell](validation/replication/smell-results.csv)

Both detectors reported all 19 metrics for all 2,555 shared tests.

Upstream stopped while it read continued documentation in one Innovation
Funding Service suite. The updated detector processed all 488 tests. We omitted
the same suite from both metric runs. This gave 464 shared tests for that
repository. [Suite that stopped upstream](https://github.com/InnovateUKGitHub/innovation-funding-service/blob/1d2272244ef18059ddd8fd99e4ee7d6c6877d8ec/robot-tests/IFS_acceptance_tests/tests/04__Comp_Admin/03__Competition_setup/02__Create_new_competition.robot#L29-L47)

## Audit of the 382 differences

We checked 382 of 382 changed pairs (100.00%) in the zero-unresolved group.
We compared the source ranges and recalculated the counts and densities from
both call graphs. All 382 changes follow the existing smell rules. The
[pair audit](validation/replication/zero-unresolved-audit.csv) gives the values,
cause, and source evidence for each pair.

| Cause | Changed pairs | What upstream missed and why the result changes |
| --- | ---: | --- |
| Ozone clone partner | 169 (44.24%) | Upstream missed a library link through `commonlib.robot`. Both keyword bodies then have the same calls, assignment counts, and argument counts. The Type 2 rule adds one clone. A direct import in a scratch copy made upstream report the same clone. [First keyword](https://github.com/apache/ozone/blob/fb3dee83d85d383bb00d3f5093b7902f2f4f5943/hadoop-ozone/dist/src/main/smoketest/lib/os.robot#L30-L35) · [Second keyword](https://github.com/apache/ozone/blob/fb3dee83d85d383bb00d3f5093b7902f2f4f5943/hadoop-ozone/dist/src/main/smoketest/env-compose.robot#L27-L32) |
| Innovation Funding Service template | 110 (28.80%) | Upstream left the template rows without calls. The updated detector passes the two cells to `Email persists on invalid login`. In each of 11 tests, the linked body exposes seven assertions. Missing Assertion falls from one to zero, and Over Checking rises from zero to seven. The pair audit gives the other eight metric changes in each test. [Template setting and rows](https://github.com/InnovateUKGitHub/innovation-funding-service/blob/1d2272244ef18059ddd8fd99e4ee7d6c6877d8ec/robot-tests/IFS_acceptance_tests/tests/01__Guest/invalid_login.robot#L7-L42) · [Template keyword](https://github.com/InnovateUKGitHub/innovation-funding-service/blob/1d2272244ef18059ddd8fd99e4ee7d6c6877d8ec/robot-tests/IFS_acceptance_tests/tests/01__Guest/Guest_commons.robot#L16-L38) |
| Ozone wrapper branches | 74 (19.37%) | Upstream did not treat alternate branches as separate calls. The updated detector follows `ELSE IF` to `Format ofs URL` and finds two more conditions. Neither contains an assertion. The Conditional Assertion count stays at one and its density changes from 1/5 to 1/7. Branch links also change which calls and argument cells the other rules visit. [Branch and target](https://github.com/apache/ozone/blob/fb3dee83d85d383bb00d3f5093b7902f2f4f5943/hadoop-ozone/dist/src/main/smoketest/lib/fs.robot#L25-L49) |
| Interpolated arguments in Ozone and Rspamd | 15 (3.93%) | Upstream treated some cells with two variable references as one variable. The updated parser keeps both references in one argument. The existing Hardcoded Values rule counts that argument. In Rspamd, `${TESTDIR}/lua/miltertest/${mtlua}` raises the count from 10 to 11. [Ozone argument](https://github.com/apache/ozone/blob/fb3dee83d85d383bb00d3f5093b7902f2f4f5943/hadoop-ozone/dist/src/main/smoketest/lib/string.robot#L20-L36) · [Rspamd argument](https://github.com/rspamd/rspamd/blob/8a2ba3a5c355209ac8db01bcf036ceb911f81258/test/functional/cases/180_milter.robot#L33-L37) |
| Harbor clone partner | 8 (2.09%) | Upstream missed the `OperatingSystem` link in `Make Swagger Client`. The updated detector links both calls to `Run And Return Rc And Output`. Each call has one argument and assigns two values. The Type 3 rule omits the logging steps. It adds one clone. [First keyword](https://github.com/goharbor/harbor/blob/afa3f6d3e4eafc8314c6a2694682dfe7ef07728a/tests/resources/Harbor-Util.robot#L181-L183) · [Second keyword](https://github.com/goharbor/harbor/blob/afa3f6d3e4eafc8314c6a2694682dfe7ef07728a/tests/resources/APITest-Util.robot#L1-L5) · [Library import](https://github.com/goharbor/harbor/blob/afa3f6d3e4eafc8314c6a2694682dfe7ef07728a/tests/robot-cases/Group0-BAT/API_LDAP.robot#L1-L7) |
| Ozone condition arguments | 4 (1.05%) | Upstream treated the first cell of `Pass Execution If` as a literal. The updated parser marks it as a condition. The Hardcoded Values rule excludes the condition. [Condition](https://github.com/apache/ozone/blob/fb3dee83d85d383bb00d3f5093b7902f2f4f5943/hadoop-ozone/dist/src/main/smoketest/compatibility/dn.robot#L22-L26) |
| APInf argument ranges | 2 (0.52%) | Upstream put the range boundary before the final `#` in `asdas#`. Robot Framework reads `asdas#` and `sampo` as two cells. The updated ranges match those cells. The count and density stay the same. [Test](https://github.com/apinf/platform/blob/673e5b690dd7547d890f3ff509de93ccb1ed9ed0/tests/Gate_1/6.profile.robot#L16-L19) |

## Fixture comparison

We ran both detectors on the tests in `validation/test`. We kept fixture
families separate. For the deep-budget family, we used the project and file
boundaries in its verifier. Both detectors found all 1,738 tests and reported
all 19 metrics for each test.

| Result | Pairs |
| --- | ---: |
| Compared | 33,022 |
| Exact matches | 27,406 (82.99%) |
| All differences | 5,616 (17.01%) |
| Count changed | 2,694 (8.16%) |
| Candidates changed | 2,644 (8.01%) |
| Only location changed | 278 (0.84%) |

Percentages use all 33,022 pairs. In the 86 fixture tests with zero unresolved
calls upstream, 1,608 of 1,634 pairs (98.41%) matched exactly.
[Fixture comparison](validation/replication/fixture-comparison.json.gz)

## Review of all changed pairs

The [full audit](validation/replication/all-differences-audit.csv.gz) covers
all 14,161 changed pairs (100.00%). Each row gives the two counts and densities,
the changes to source ranges, and the available call and argument evidence.
The audit uses the declaration line to identify tests with the same name in one
file.

The audit groups the 14,161 pairs by the main evidence. It shows changes to
keyword links, types, or reachable calls for 10,378 pairs (73.29%). It shows
changes to arguments for 2,155 pairs (15.22%), clone membership or clone ranges
for 1,014 pairs (7.16%), and direct steps or their source ranges for 601 pairs
(4.24%). The other 13 pairs (0.09%) relate to empty or disabled fixtures.

We recalculated both counts and densities for 6,489 pairs (45.82%). For the
other 7,672 pairs (54.18%), we used the reported count and recalculated the
density. These checks reproduced the values in both detectors.

| Source example | Effect on the metric |
| --- | --- |
| Harbor calls `OperatingSystem.File Should Exist` and `Process Should Be Running` in `Docker-Util.robot`. [Resource](https://github.com/goharbor/harbor/blob/afa3f6d3e4eafc8314c6a2694682dfe7ef07728a/tests/resources/Docker-Util.robot#L135-L143) | Upstream missed these two library assertions. The updated detector follows both links. The Over Checking count in `Distro Harbor Offline` changes from one to three. |
| The `embedded_matrix` fixtures call a computed keyword in a `FOR` loop. [Suite](validation/test/broad_dynamic_projects/embedded_matrix/suite.robot#L18-L23) | Upstream counted `FOR` and `END` as calls. The updated detector reads them as loop markers. Both detectors follow the computed call to two assertions. In `evaluate_lambda / loop`, the Over Checking density changes from 2/8 to 2/6. |
| Innovation Funding Service logs out after it loads the Login Actions resource. [Resource](https://github.com/InnovateUKGitHub/innovation-funding-service/blob/1d2272244ef18059ddd8fd99e4ee7d6c6877d8ec/robot-tests/IFS_acceptance_tests/resources/keywords/Login_actions.robot#L14-L24) | The updated detector links the login setup to Selenium keywords that upstream missed. The setup length for `Log-out` increases from five to 12 calls. |
| `Override Fixtures` gives `NONE` for setup and teardown. Innovation Funding Service also has tests with an empty fixture setting. [Fixture suite](validation/test/size_accuracy/fixtures/suite.robot#L10-L13) · [Empty teardown](https://github.com/InnovateUKGitHub/innovation-funding-service/blob/1d2272244ef18059ddd8fd99e4ee7d6c6877d8ec/robot-tests/IFS_acceptance_tests/tests/02__Applicant/02__Invites_and_Collaboration/05__Assign_and_Re-Assign.robot#L123-L130) | Upstream treated `NONE` as a call and counted empty fixture entries. The updated detector counts active fixtures. The two fixture metrics do not apply to `Override Fixtures`. |

This comparison measures agreement between the detectors. It does not measure
precision against an independent set of manual labels.

## Repeat the comparison

Run these commands from the repository root. The script uses the saved upstream
results. Add `--rebuild-baseline` to run upstream again and save a new corpus
under `target/study-validation/`.

```sh
python3 -m venv .venv-validation
.venv-validation/bin/python -m pip install robotframework==7.5.1
mvn -Pstandalone -DskipTests -Djacoco.skip=true -Dlicense.skipCheckLicense=true package
.venv-validation/bin/python validation/replication/compare.py \
  --python .venv-validation/bin/python \
  --expect validation/replication/reference-comparison.json.gz
```

To compare the fixtures, first run the study comparison with
`--rebuild-baseline`. Then run the fixture comparison with the upstream build.

```sh
.venv-validation/bin/python validation/replication/compare_fixtures.py \
  --python .venv-validation/bin/python \
  --upstream-target target/study-validation/ikora-smells-702fa0cb732391944c685eb52205b9a29def3513/target
```
