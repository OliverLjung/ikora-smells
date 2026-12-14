#!/usr/bin/env python3
"""Compare detectors on each fixture family, keeping build failures visible."""

import argparse
from concurrent.futures import ThreadPoolExecutor
import json
import os
from pathlib import Path
import shutil
import subprocess

from compare import HERE, ROOT, compare, duplicates, read_export, save_json, sha, suite_names, test_index, upstream_classpath


def export(source, output, classes, classpath, python, version, timeout, cache, ignore):
    log_path = output / f"{version}.log"
    raw = output / f"{version}.tsv"
    try:
        with log_path.open("wb") as log:
            result = subprocess.run(
                ["java", "-XX:ActiveProcessorCount=2",
                 f"-Dikora.libdoc.cache={cache}", "-cp", os.pathsep.join((str(classes), classpath)),
                 "ExportSmells", str(source), str(raw), str(python), version, str(source), *ignore],
                cwd=source, stdout=log, stderr=subprocess.STDOUT, timeout=timeout,
            )
    except subprocess.TimeoutExpired:
        return None, "timeout"
    if result.returncode:
        lines = log_path.read_text(encoding="utf-8", errors="replace").splitlines()
        exception = next((line for line in lines if line.startswith("Exception in thread")), None)
        return None, exception or f"exit status {result.returncode}"
    return read_export(raw), None


def projects(family):
    if family.name != "deep_python_analysis_budget":
        yield family.name, family, ()
        return
    # Match the independent projects and single-file budget cases in verify_deep.py.
    for folder in sorted((family / "python_imports").glob("*/*")):
        yield f"{family.name}/{folder.relative_to(family).as_posix()}", folder, ()
    for suite in sorted((family / "budget").rglob("*.robot")):
        ignore = tuple(p.name for p in suite.parent.glob("*.robot") if p != suite)
        yield f"{family.name}/{suite.relative_to(family).as_posix()}", suite.parent, ignore


def census_differences(declarations, exports):
    repeated = duplicates(((file, name) for file, name, _ in declarations),
                          *(suite_names(data) for data in exports.values() if data is not None))
    declared = {(file, name, line) if (file, name) in repeated else (file, name) for file, name, line in declarations}
    differences = {}
    for version, data in exports.items():
        if data is not None:
            found = set(test_index(data, repeated))
            differences[version] = {
                "missing_declarations": sorted(declared - found), "extra_tests": sorted(found - declared),
            }
    return differences


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--python", type=Path, required=True)
    parser.add_argument("--upstream-target", type=Path, required=True)
    parser.add_argument("--candidate-jar", type=Path, default=ROOT / "target/ikora-smells-0.1.20-SNAPSHOT-all.jar")
    parser.add_argument("--work-dir", type=Path, default=ROOT / "target/validation-fixture-comparison")
    parser.add_argument("--jobs", type=int, default=4)
    parser.add_argument("--timeout", type=int, default=120, help="Seconds per detector and family")
    parser.add_argument("--family", help="Run only this top-level fixture family")
    args = parser.parse_args()
    fixtures = ROOT / "validation/test"
    work = args.work_dir.resolve()
    python = args.python.absolute()
    previous, previous_hash = upstream_classpath(args.upstream_target.resolve())
    candidate = str(args.candidate_jar.resolve(strict=True))
    cache = work / "libdoc"
    cache.mkdir(parents=True, exist_ok=True)
    classes = work / "classes"
    classes.mkdir(exist_ok=True)
    subprocess.run(["javac", "-encoding", "UTF-8", "-cp", previous, "-d", str(classes),
                    str(HERE / "ExportSmells.java")], check=True)

    def run(project):
        name, folder, ignore = project
        output = work / name
        copy = output / "source"
        shutil.copytree(folder, copy, dirs_exist_ok=True, ignore=shutil.ignore_patterns("__pycache__", "*.pyc"))
        raw = {}
        errors = {}
        for version, path in (("old", previous), ("new", candidate)):
            raw[version], err = export(copy, output, classes, path, python, version, args.timeout, cache, ignore)
            if err:
                errors[version] = err
        census = subprocess.run([str(python), str(HERE / "robot_census.py"), str(copy)],
                                stdout=subprocess.PIPE, text=True, check=True)
        declarations = [row for row in json.loads(census.stdout) if row[0] not in ignore]
        result = {
            "declarations": len(declarations),
            "detector_errors": errors,
            "reported_tests": {version: len(data["tests"]) if data else None for version, data in raw.items()},
            "export_failures": {version: sum("error" in test for test in data["tests"]) if data else None
                                for version, data in raw.items()},
            "robot_census": census_differences(declarations, raw),
        }
        if not errors:
            result["comparison"] = compare(raw["old"], raw["new"])
        print(name, result["reported_tests"], errors, flush=True)
        return name, result

    families = sorted(folder for folder in fixtures.iterdir() if folder.is_dir() and any(folder.rglob("*.robot"))
                      and (args.family is None or folder.name == args.family))
    if not families:
        parser.error("No fixture families match")
    with ThreadPoolExecutor(args.jobs) as workers:
        results = dict(workers.map(run, (project for family in families for project in projects(family))))
    save_json(work / "comparison.json.gz", {
        "families": results, "upstream_jar_sha256": previous_hash,
        "candidate_jar_sha256": sha(Path(candidate)), "timeout_seconds": args.timeout,
    })


if __name__ == "__main__":
    main()
