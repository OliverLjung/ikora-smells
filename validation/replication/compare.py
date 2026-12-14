#!/usr/bin/env python3
"""Compare two Ikora detectors on the public snapshots in the replication package."""

import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
import csv
import gzip
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import shutil
import subprocess
from urllib.request import urlretrieve
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
UPSTREAM = "702fa0cb732391944c685eb52205b9a29def3513"
SCHEMA = 2


def command(args, **kwargs):
    return subprocess.run([str(x) for x in args], check=True, **kwargs)


def checkout(work, repository, revision, subtree=None):
    name = f"{repository.split('/')[-1]}-{revision}"
    archive = work / f"{name}.zip"
    if not archive.exists():
        temporary = archive.with_suffix(".part")
        urlretrieve(f"https://codeload.github.com/{repository}/zip/{revision}", temporary)
        temporary.replace(archive)
    with ZipFile(archive) as source:
        if source.comment.decode("ascii") != revision:
            raise ValueError(f"{archive} does not identify commit {revision}")
        directory = source.infolist()[0].filename.split("/", 1)[0]
        prefix = f"{directory}/{subtree}/" if subtree else f"{directory}/"
        for member in source.infolist():
            path = PurePosixPath(member.filename)
            if not member.filename.startswith(prefix) or member.is_dir():
                continue
            if path.is_absolute() or ".." in path.parts or "\\" in member.filename:
                raise ValueError(f"Invalid archive path: {member.filename}")
            output = io_path(work.joinpath(name, *path.parts[1:]))
            output.parent.mkdir(parents=True, exist_ok=True)
            if not output.exists():
                with source.open(member) as content, output.open("wb") as stream:
                    shutil.copyfileobj(content, stream)
    return work / name / subtree if subtree else work / name


def io_path(path):
    if os.name == "nt" and len(str(path.absolute())) >= 248:
        return Path("\\\\?\\" + str(path.absolute()))
    return path


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def fingerprint(root, revision):
    # Use an extended path for the full walk when a repository contains long names.
    source = Path("\\\\?\\" + str(root.absolute())) if os.name == "nt" else root
    entries = [(p.relative_to(source).as_posix(), sha(p)) for p in source.rglob("*") if p.is_file()]
    if not entries:
        raise ValueError(f"No source files in {root}")
    return {"revision": revision, "files": len(entries),
            "sha256": hashlib.sha256(json.dumps(sorted(entries), separators=(",", ":")).encode()).hexdigest()}


def load_json(path):
    opener = gzip.open if path.suffix == ".gz" else open
    with opener(path, "rt", encoding="utf-8") as stream:
        return json.load(stream)


def save_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(data, sort_keys=True, ensure_ascii=False, indent=2) + "\n"
    if path.suffix == ".gz":
        with path.open("wb") as output, gzip.GzipFile(filename="", fileobj=output, mode="wb", mtime=0) as stream:
            stream.write(text.encode("utf-8"))
    else:
        path.write_text(text, encoding="utf-8")


def read_export(path):
    tests, diagnostics = [], []
    test = None
    with path.open(encoding="utf-8", newline="") as stream:
        for kind, file, name, *cells in csv.reader(stream, delimiter="\t"):
            key = (file, name)
            if kind == "diagnostic":
                diagnostics.append([file, name, *cells])
            elif kind == "test":
                test = {"file": file, "name": name, "line": int(cells[0]), "metrics": {}}
                tests.append(test)
            elif test is None or key != (test["file"], test["name"]):
                raise ValueError(f"Export row before test declaration: {key}")
            elif kind == "failure":
                test["error"], = cells
            elif kind == "unresolved":
                test["unresolved_calls"] = int(cells[0])
            elif kind == "unresolved_failure":
                test["unresolved_error"], = cells
            elif kind == "metric":
                smell, raw, density = cells
                metrics = test["metrics"]
                if smell in metrics:
                    raise ValueError(f"Duplicate metric: {key}, {smell}")
                metrics[smell] = {"count": raw, "density": density, "locations": []}
            elif kind == "location":
                smell, source, *bounds = cells
                test["metrics"][smell]["locations"].append(
                    [source, *(int(value) if value else None for value in bounds)])
            else:
                raise ValueError(f"Unknown export row: {kind}")
    for test in tests:
        for metric in test["metrics"].values():
            metric["locations"].sort(key=lambda row: (row[0], *(n if n is not None else -1 for n in row[1:])))
    return {"tests": sorted(tests, key=lambda test: (test["file"], test["name"], test["line"])),
            "diagnostics": sorted(diagnostics)}


def run_detector(work, source, checkout_root, classpath, python, name, ignore=()):
    raw = work / f"{name}.tsv"
    with (work / f"{name}.log").open("wb") as log:
        command(["java", "-XX:ActiveProcessorCount=2",
                 f"-Dikora.libdoc.cache={work / 'libdoc'}", "-cp", classpath,
                 HERE / "ExportSmells.java", source, raw, python, name, checkout_root, *ignore],
                cwd=source, stdout=log, stderr=subprocess.STDOUT)
    return read_export(raw)


def duplicates(*groups):
    return {key for group in groups for key, count in Counter(group).items() if count > 1}


def suite_names(corpus):
    return ((test["file"], test["name"]) for test in corpus["tests"])


def test_index(corpus, repeated):
    tests = {}
    for test in corpus["tests"]:
        key = test["file"], test["name"]
        if key in repeated:
            key += (test["line"],)
        if key in tests:
            raise ValueError(f"Duplicate test identity: {key}")
        tests[key] = test
    return tests


def compare(old, new, repeated=None):
    if repeated is None:
        repeated = duplicates(suite_names(old), suite_names(new))
    old_tests = test_index(old, repeated)
    new_tests = test_index(new, repeated)
    common = old_tests.keys() & new_tests.keys()
    changes, missing_metrics, failures = [], [], []
    changed_tests = set()
    summary = Counter()
    types = {}
    for key in sorted(common):
        before, after = old_tests[key], new_tests[key]
        if "error" in before or "error" in after:
            failures.append({"test": key, "old": before.get("error"), "new": after.get("error")})
            continue
        summary["compared_tests"] += 1
        a, b = before["metrics"], after["metrics"]
        for smell in sorted(a.keys() ^ b.keys()):
            missing_metrics.append({"test": key, "smell": smell, "present_in": "old" if smell in a else "new"})
        for smell in sorted(a.keys() & b.keys()):
            summary["compared_metrics"] += 1
            previous, current = a[smell], b[smell]
            fields = {}
            for field in ("count", "density"):
                if previous[field] != current[field]:
                    fields[field] = {"old": previous[field], "new": current[field]}
            pre = Counter(map(tuple, previous["locations"]))
            post = Counter(map(tuple, current["locations"]))
            if pre != post:
                fields["locations"] = {"removed": list((pre - post).elements()),
                                       "added": list((post - pre).elements())}
            if fields:
                changed_tests.add(key)
                summary["changed_metrics"] += 1
                types.setdefault(smell, Counter()).update(fields.keys())
                summary.update(fields.keys())
                changes.append({"test": key, "smell": smell, **fields})
    summary["changed_tests"] = len(changed_tests)
    summary["matching_metrics"] = summary["compared_metrics"] - summary["changed_metrics"]
    for label, tests in (("old", old_tests), ("new", new_tests)):
        summary[f"{label}_tests"] = len(tests)
        summary[f"{label}_diagnostics"] = len((old if label == "old" else new)["diagnostics"])
    result = {
        "summary": dict(summary),
        "changes_by_smell": {k: dict(v) for k, v in sorted(types.items())},
        "only_in_old": sorted(old_tests.keys() - new_tests.keys()),
        "only_in_new": sorted(new_tests.keys() - old_tests.keys()),
        "missing_metrics": missing_metrics,
        "failures": failures,
        "changes": changes,
    }
    if any("unresolved_calls" in old_tests[key] or "unresolved_error" in old_tests[key] for key in common):
        zero = {key for key in common if old_tests[key].get("unresolved_calls") == 0}
        incomplete = {entry["test"] for entry in failures + missing_metrics}
        changed = [entry for entry in changes if entry["test"] in zero]
        changed_keys = {entry["test"] for entry in changed}
        result["upstream_zero_unresolved"] = {
            "tests": len(zero),
            "matching_tests": len(zero - changed_keys - incomplete),
            "incomplete_tests": len(zero & incomplete),
            "changed_tests": len(changed_keys),
            "changed_metrics": len(changed),
            "compared_metrics": sum(len(old_tests[key]["metrics"].keys() & new_tests[key]["metrics"].keys())
                                    for key in zero if "error" not in old_tests[key] and "error" not in new_tests[key]),
            "unavailable_tests": sum("unresolved_calls" not in old_tests[key] for key in common),
            "changes": changed,
        }
    return result


def build_upstream(work):
    upstream = checkout(work, "serval-uni-lu/ikora-smells", UPSTREAM)
    maven = shutil.which("mvn")
    if not maven:
        raise ValueError("Maven is required to build the upstream detector")
    command([maven, "-B", "-Dmaven.test.skip=true", "-Djacoco.skip=true", "-Dlicense.skipCheckLicense=true",
             "package", "org.apache.maven.plugins:maven-dependency-plugin:3.7.0:build-classpath",
             "-Dmdep.outputFile=target/runtime-classpath.txt", "-DincludeScope=runtime"], cwd=upstream)
    return upstream / "target"


def upstream_classpath(target):
    jar = target / "ikora-smells-0.1.20-SNAPSHOT.jar"
    dependencies = (target / "runtime-classpath.txt").read_text(encoding="utf-8-sig").strip()
    return os.pathsep.join((str(jar), dependencies)), sha(jar)


def compare_project(project, work, python, jar, baseline, upstream):
    name = project["name"]
    output = work / name
    output.mkdir(parents=True, exist_ok=True)
    source = checkout(work / "sources", project["repository"], project["revision"], project["folder"])
    identity = fingerprint(source, project["revision"])
    if identity != project["source"]:
        raise ValueError(f"{name}: source files differ from the manifest")
    checkout_root = source.parents[len(PurePosixPath(project["folder"]).parts) - 1]
    for folder, expected in project.get("support", {}).items():
        support = checkout(work / "sources", project["repository"], project["revision"], folder)
        if fingerprint(support, project["revision"]) != expected:
            raise ValueError(f"{name}: support files differ from the manifest in {folder}")
    identity["support"] = project.get("support", {})
    exclusion = project.get("upstream_parse_failure")
    ignore = [exclusion["file"]] if exclusion else []
    identity["excluded_files"] = ignore

    if upstream is not None:
        classpath, jar_sha = upstream
        if exclusion:
            try:
                run_detector(output, source, checkout_root, classpath, python, "old-full")
            except subprocess.CalledProcessError:
                if exclusion["exception"] not in (output / "old-full.log").read_text(encoding="utf-8"):
                    raise
            else:
                raise ValueError(f"{name}: the recorded upstream failure did not occur")
        old = run_detector(output, source, checkout_root, classpath, python, "old", ignore)
        old.update(source=identity, upstream_jar_sha256=jar_sha)
        save_json(output / "baseline.json.gz", old)
    else:
        old = baseline[name]
        if old["source"] != identity:
            raise ValueError(f"{name}: source files differ from the baseline")
    new = run_detector(output, source, checkout_root, str(jar), python, "new", ignore)
    new.update(source=identity)
    save_json(output / "candidate.json.gz", new)
    declarations = command([python, HERE / "robot_census.py", source], capture_output=True, text=True)
    declarations = json.loads(declarations.stdout)
    save_json(output / "robot-census.json", declarations)
    included = [row for row in declarations if row[0] not in ignore]
    repeated = duplicates(suite_names(old), suite_names(new),
                          ((file, name) for file, name, _ in included))
    declared = {(file, name, line) if (file, name) in repeated else (file, name) for file, name, line in included}
    differences = compare(old, new, repeated)
    differences["robot_census"] = {"declarations": len(included)}
    for label, corpus in (("old", old), ("new", new)):
        detected = set(test_index(corpus, repeated))
        differences["robot_census"][label] = {
            "missing_declarations": sorted(declared - detected),
            "extra_tests": sorted(detected - declared),
        }
    if exclusion:
        full = run_detector(output, source, checkout_root, str(jar), python, "new-full")
        save_json(output / "candidate-full.json.gz", full)
        differences["full_snapshot"] = {
            "upstream_error": exclusion["exception"],
            "excluded_file": exclusion["file"],
            "robot_declarations": len(declarations),
            "updated_tests": len(full["tests"]),
            "updated_failures": sum("error" in test for test in full["tests"]),
        }
    save_json(output / "comparison.json", differences)
    print(name, json.dumps(differences["summary"], sort_keys=True), flush=True)
    return name, old, differences


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--candidate-jar", type=Path, default=ROOT / "target/ikora-smells-0.1.20-SNAPSHOT-all.jar")
    parser.add_argument("--python", type=Path, required=True, help="Python executable with Robot Framework 7.5.1")
    parser.add_argument("--work-dir", type=Path, default=ROOT / "target/study-validation")
    parser.add_argument("--manifest", type=Path, default=HERE / "projects.json")
    parser.add_argument("--baseline", type=Path, default=HERE / "baseline.json.gz")
    parser.add_argument("--rebuild-baseline", action="store_true", help="Run upstream and save its results in the work directory")
    parser.add_argument("--upstream-target", type=Path, help="Use an already-built target directory for the pinned upstream revision")
    parser.add_argument("--expect", type=Path, help="Check all differences against a previous comparison")
    parser.add_argument("--jobs", type=int, default=2)
    args = parser.parse_args()
    work = args.work_dir.resolve()
    jar = args.candidate_jar.resolve(strict=True)
    # Keep a virtual environment's executable path even if it is a symbolic link.
    python = args.python.absolute()
    robot = command([python, "-c", "import robot; print(robot.__version__)"], capture_output=True, text=True).stdout.strip()
    if robot != "7.5.1":
        parser.error(f"Robot Framework 7.5.1 is required (found {robot})")
    if args.jobs < 1:
        parser.error("--jobs must be positive")
    if args.upstream_target and not args.rebuild_baseline:
        parser.error("--upstream-target requires --rebuild-baseline")
    manifest = load_json(args.manifest)
    work.mkdir(parents=True, exist_ok=True)
    (work / "sources").mkdir(exist_ok=True)
    upstream = None
    if args.rebuild_baseline:
        upstream = upstream_classpath(args.upstream_target.resolve() if args.upstream_target else build_upstream(work))
        baseline = {}
    else:
        saved = load_json(args.baseline)
        if (saved["schema"], saved["upstream_revision"], saved["robotframework"]) != (SCHEMA, UPSTREAM, robot):
            parser.error("The baseline does not match the upstream revision or validation environment")
        baseline = saved["projects"]

    projects = sorted(manifest["projects"], key=lambda project: project["name"])
    failures, reports = {}, {}
    with ThreadPoolExecutor(args.jobs) as pool:
        jobs = {p["name"]: pool.submit(compare_project, p, work, python, jar, baseline, upstream) for p in projects}
        for name, future in jobs.items():
            try:
                _, old, diff = future.result()
                baseline[name] = old
                reports[name] = diff
            except Exception as error:
                failures[name] = str(error)
                print(f"{name}: {error}", flush=True)

    if args.rebuild_baseline:
        save_json(work / "baseline.json.gz", {
            "schema": SCHEMA, "upstream_revision": UPSTREAM, "upstream_core": "0.1.20",
            "robotframework": robot, "projects": baseline,
        })
    result = {"schema": SCHEMA, "robotframework": robot, "candidate_jar_sha256": sha(jar),
              "projects": reports, "failures": failures}
    save_json(work / "comparison.json.gz", result)
    if failures:
        parser.exit(1, f"Comparison failed for {len(failures)} projects. See {work}.\n")
    if args.expect:
        # A rebuilt JAR can have different bytes with the same results.
        actual = load_json(work / "comparison.json.gz")
        expected = load_json(args.expect)
        for comparison in (actual, expected):
            comparison.pop("candidate_jar_sha256", None)
        if actual != expected:
            parser.exit(1, f"The comparison differs from {args.expect}. See {work / 'comparison.json.gz'}.\n")


if __name__ == "__main__":
    main()
