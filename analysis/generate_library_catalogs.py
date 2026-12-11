#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Create editable library catalogs from Ikora classification coverage reports."""

import argparse
from collections import defaultdict
import json
from pathlib import Path
import re
from tempfile import NamedTemporaryFile


# Match Java's Unicode whitespace and trailing/leading ASCII-control trimming.
KEYWORD_SEPARATORS = re.compile(r"[_\x09-\x0d \x85\xa0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000]")
JAVA_TRIM = "".join(chr(code) for code in range(33))


def keyword_key(name):
    return KEYWORD_SEPARATORS.sub("", name).lower().strip(JAVA_TRIM)


def read_object(path):
    def unique_fields(pairs):
        fields = {}
        for key, value in pairs:
            if key in fields:
                raise ValueError(f"duplicate JSON key {key!r}")
            fields[key] = value
        return fields

    try:
        value = json.loads(path.read_text(encoding="utf-8-sig"), object_pairs_hook=unique_fields)
        if not isinstance(value, dict):
            raise ValueError("expected a JSON object")
        return value
    except (OSError, ValueError) as error:
        raise ValueError(f"{path}: {error}") from error


def report_usage(report, path):
    sites = defaultdict(set)
    tests = defaultdict(set)
    records = report.get("tests", [])
    if not isinstance(records, list):
        raise ValueError(f"{path}: expected a list of test coverage records")
    for test in records:
        try:
            identity = (test["source"], test["test"], test.get("version"))
            for library, coverage in test.get("libraries", {}).items():
                for call in coverage["unknown_calls"]:
                    key = (library, keyword_key(call["keyword"]))
                    sites[key].add((call["source"], call["line"], call["column"]))
                    tests[key].add(identity)
        except (AttributeError, KeyError, TypeError) as error:
            raise ValueError(f"{path}: invalid per-test UNKNOWN call details") from error
    return sites, tests


def observed_keywords(reports):
    paths = sorted(reports.glob("*.classification-coverage.json"))
    if not paths:
        raise ValueError(f"{reports}: no classification coverage reports found")
    observed, usage = {}, {}
    for path in paths:
        report = read_object(path)
        libraries = report.get("libraries")
        if not isinstance(libraries, dict):
            raise ValueError(f"{path}: expected a library summary")
        sites, tests = report_usage(report, path)
        for library, stats in libraries.items():
            names = stats.get("unknown_keywords") if isinstance(stats, dict) else None
            if (not library.strip() or not isinstance(names, list)
                    or any(not isinstance(name, str) or not keyword_key(name) for name in names)):
                raise ValueError(f"{path}: invalid UNKNOWN keyword summary for {library!r}")
            if names:
                observed.setdefault(library, set()).update(names)
            for key in {(library, keyword_key(name)) for name in names}:
                counts = usage.get(key, (0, 0))
                if counts is None or key not in sites:
                    usage[key] = None
                else:
                    usage[key] = (counts[0] + len(sites[key]), counts[1] + len(tests[key]))
    return observed, usage


def existing_catalogs(directory):
    catalogs = {}
    for path in sorted(directory.glob("*-catalog.json")):
        data = read_object(path)
        library, keywords = data.get("library"), data.get("keywords")
        if not isinstance(library, str) or not library.strip() or not isinstance(keywords, dict):
            raise ValueError(f"{path}: expected a library identifier and keyword types")
        if library in catalogs:
            raise ValueError(f"{path}: duplicate catalog for {library!r}")
        keys = {keyword_key(name) for name in keywords}
        if "" in keys or len(keys) != len(keywords) or any(not isinstance(kind, str) for kind in keywords.values()):
            raise ValueError(f"{path}: invalid keyword types or duplicate normalized names")
        catalogs[library] = (path, data, keys)
    return catalogs


def catalog_path(directory, library, reserved):
    stem = re.sub(r"[^a-zA-Z0-9._-]+", "-", library).strip(".-_")[:100] or "library"
    name = f"{stem}-catalog.json"
    number = 2
    while name.casefold() in reserved:
        name = f"{stem}-{number}-catalog.json"
        number += 1
    reserved.add(name.casefold())
    return directory / name


def write_json(path, data):
    temporary = None
    try:
        with NamedTemporaryFile(mode="w", encoding="utf-8", dir=path.parent, delete=False) as stream:
            temporary = Path(stream.name)
            json.dump(data, stream, ensure_ascii=False, indent=2)
            stream.write("\n")
        temporary.replace(path)
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)


def generate(reports, directory):
    observed, usage = observed_keywords(reports)
    if directory.exists() and not directory.is_dir():
        raise ValueError(f"{directory}: expected a directory")
    catalogs = existing_catalogs(directory)
    reserved = {path.name.casefold() for path in directory.iterdir()} if directory.exists() else set()
    changed = added = 0
    summary = []
    for library, names in sorted(observed.items()):
        if library in catalogs:
            path, data, known = catalogs[library]
        else:
            path = catalog_path(directory, library, reserved)
            data, known = {"library": library, "keywords": {}}, set()
        count = 0
        catalog_names = {keyword_key(name): name for name in data["keywords"]}
        summarized = set()
        for name in sorted(names):
            key = keyword_key(name)
            if key not in known:
                data["keywords"][name] = "UNKNOWN"
                known.add(key)
                catalog_names[key] = name
                count += 1
            if key not in summarized:
                summarized.add(key)
                catalog_name = catalog_names[key]
                site_count, test_count = usage[(library, key)] or (None, None)
                summary.append(dict(library=library, keyword=catalog_name, call_sites=site_count,
                                    tests=test_count, catalog_type=data["keywords"][catalog_name]))
        if count:
            directory.mkdir(parents=True, exist_ok=True)
            write_json(path, data)
            changed += 1
            added += count
    summary.sort(key=lambda row: (-(row["tests"] or 0), -(row["call_sites"] or 0), row["library"], row["keyword"]))
    directory.mkdir(parents=True, exist_ok=True)
    write_json(directory / "unknown-keyword-summary.json", {"keywords": summary})
    return changed, added


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reports", nargs="?", type=Path, default=Path("test_smells_logs"),
                        help="directory with per-commit coverage reports (default: test_smells_logs)")
    parser.add_argument("--output-dir", type=Path, default=Path(__file__).resolve().parent / "library-catalogs",
                        help="catalog directory (default: library-catalogs beside this script)")
    args = parser.parse_args()
    try:
        changed, added = generate(args.reports, args.output_dir)
    except (OSError, ValueError) as error:
        parser.exit(1, f"{error}\n")
    print(f"Added {added} UNKNOWN keywords across {changed} catalogs.")
    print(f"Usage summary: {args.output_dir / 'unknown-keyword-summary.json'}")


if __name__ == "__main__":
    main()
