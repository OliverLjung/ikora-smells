#!/bin/sh
# Usage: sh run.sh <path-to-ikora-smells-all.jar> [python-with-robotframework] [fixture-name ...]
#        sh run.sh <jar> [python] --generated N [--seed S] [--stress] [fixture-name ...]
# --generated N: generate N composite fixtures with gen_composite.py into a temp dir (seed S, default 14;
# --stress = larger/deeper combinations), check them, delete the temp dir. Without fixture names only the
# generated fixtures are checked; with fixture names the named static fixtures are checked first.
#        sh run.sh <jar> [python] --perf SECONDS [fixture-name ...]
# --perf SECONDS: run only the performance fixtures in perf/ (separate checker root, never part of the default run)
# under `timeout SECONDS`; exit code 124 = the analysis did not finish in time (requirement violated).
#        sh run.sh <jar> [python] --stress-budget light|medium|heavy|all [--seed S]
# --stress-budget (round 19): generate budget stress sets with gen_budget_stress.py into a temp dir, check them at the
# DEFAULT budget (do not set BUDGET), then evaluate share / order / caller-count / static-defect criteria; temp dir deleted.
# Timeout note: a --generated run can exceed a short external time limit (the checker analyses every fixture in one
# JVM and each test is built from several resource files). Set CHECK_TIMEOUT=<seconds> to wrap the java call(s) in
# `timeout` (exit 124 on expiry), or give the external runner a larger limit (e.g. 1800 s for --generated 20, more
# for --stress); reduce N or split by --seed instead of relying on a short default.
HERE="$(cd "$(dirname "$0")" && pwd)"
JAR="$1"
if [ -z "$JAR" ]; then echo "usage: sh run.sh <jar> [python] [--generated N [--seed S] [--stress]] [fixture ...]"; exit 2; fi
shift
# Pull the optional generator flags out of the arguments; everything else is kept in order.
GEN=""
PERF=""
BSTRESS=""
SEED_GIVEN=""
SEED="14"
STRESS=""
n=$#
i=0
while [ "$i" -lt "$n" ]; do
  a="$1"
  shift
  i=$((i + 1))
  case "$a" in
    --generated|--seed|--perf|--stress-budget)
      if [ "$i" -ge "$n" ]; then echo "$a needs a value" >&2; exit 2; fi
      v="$1"
      shift
      i=$((i + 1))
      case "$a" in --generated) GEN="$v" ;; --perf) PERF="$v" ;; --stress-budget) BSTRESS="$v" ;; *) SEED="$v"; SEED_GIVEN=1 ;; esac
      ;;
    --stress) STRESS="--stress" ;;
    *) set -- "$@" "$a" ;;
  esac
done
if [ -n "$1" ] && [ -x "$1" ]; then LIBDOC_PYTHON="$1"; export LIBDOC_PYTHON; shift; fi

# Optional work budget for the analysis (round 15b): BUDGET=<units> is exported as IKORA_ANALYSIS_WORK_BUDGET.
if [ -n "$BUDGET" ]; then IKORA_ANALYSIS_WORK_BUDGET="$BUDGET"; export IKORA_ANALYSIS_WORK_BUDGET; fi

if [ -n "$PERF" ]; then
  cd "$HERE/perf/fixtures" || exit 2
  exec timeout "$PERF" java -cp "$JAR" "$HERE/CheckFixtures.java" "$HERE/perf" "$@"
fi

# Optional wall-clock limit for the checker (CHECK_TIMEOUT seconds); empty = no limit.
if [ -n "$CHECK_TIMEOUT" ]; then TO="timeout $CHECK_TIMEOUT"; else TO=""; fi

if [ -n "$BSTRESS" ]; then
  # Round 19: --stress-budget light|medium|heavy|all [--seed S]: generate with gen_budget_stress.py, check, evaluate the
  # workload-independent criteria (share, order, number of callers, static defects). Seed default: the profile's own.
  BGENPY="${LIBDOC_PYTHON:-python3}"
  BTMP="$(mktemp -d)" || exit 2
  trap 'rm -rf "$BTMP"' EXIT
  BSEED=""
  if [ -n "$SEED_GIVEN" ]; then BSEED="--seed $SEED"; fi
  "$BGENPY" "$HERE/gen_budget_stress.py" --profile "$BSTRESS" --out "$BTMP" $BSEED || exit 2
  cd "$BTMP/fixtures" || exit 2
  $TO java -cp "$JAR" "$HERE/CheckFixtures.java" "$BTMP" > "$BTMP/checker.out" 2>&1
  CSTATUS=$?
  cat "$BTMP/checker.out"
  "$BGENPY" "$HERE/gen_budget_stress.py" --evaluate "$BTMP/checker.out" --spec "$BTMP/budget_stress_spec.json"
  ESTATUS=$?
  if [ "$CSTATUS" -ne 0 ]; then exit "$CSTATUS"; fi
  exit "$ESTATUS"
fi

if [ -z "$GEN" ]; then
  cd "$HERE/fixtures" || exit 2
  exec $TO java -cp "$JAR" "$HERE/CheckFixtures.java" "$HERE" "$@"
fi

STATUS=0
if [ $# -gt 0 ]; then
  (cd "$HERE/fixtures" && $TO java -cp "$JAR" "$HERE/CheckFixtures.java" "$HERE" "$@")
  STATUS=$?
fi
GENPY="${LIBDOC_PYTHON:-python3}"
TMPGEN="$(mktemp -d)" || exit 2
trap 'rm -rf "$TMPGEN"' EXIT
"$GENPY" "$HERE/gen_composite.py" --seed "$SEED" --count "$GEN" --out "$TMPGEN" $STRESS || exit 2
cd "$TMPGEN/fixtures" || exit 2
$TO java -cp "$JAR" "$HERE/CheckFixtures.java" "$TMPGEN"
GSTATUS=$?
if [ "$GSTATUS" -ne 0 ]; then STATUS="$GSTATUS"; fi
exit "$STATUS"
