#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Summarize unresolved Robot Framework calls across Ikora reports."""

import argparse
from collections import Counter
import json
from pathlib import Path
from tempfile import NamedTemporaryFile


GROUPS = {
    "by_reason": ("resolution_reason",),
    "by_dynamic_origin": ("dynamic_origin",),
    "by_keyword": ("keyword",),
    "by_site": ("source", "line", "column", "keyword"),
}


def is_report(path):
    return path.name == "unresolved.json" or path.name.endswith(".unresolved.json")


def rank(fields, calls, tests):
    return [dict(zip(fields, key), unresolved_calls=count, affected_tests=tests[key])
            for key, count in sorted(calls.items(), key=lambda item: (-tests[item[0]], -item[1], item[0]))]


def summarize(directory):
    paths = sorted(path for path in directory.iterdir() if is_report(path) and path.is_file())
    if not paths:
        raise ValueError(f"{directory}: no unresolved-call reports found")

    calls = {name: Counter() for name in GROUPS}
    tests = {name: Counter() for name in GROUPS}
    reports = []
    for path in paths:
        report = dict(report=path.name, test_records=0, affected_tests=0, unresolved_calls=0)
        try:
            rows = json.loads(path.read_text(encoding="utf-8-sig"))
            if not isinstance(rows, list):
                raise ValueError("expected an array of test records")
            for row in rows:
                entries = row.get("calls") if isinstance(row, dict) else None
                if not isinstance(entries, list):
                    raise ValueError("expected a list of unresolved calls for each test")
                report["test_records"] += 1
                report["affected_tests"] += bool(entries)
                report["unresolved_calls"] += len(entries)
                seen = {name: set() for name in GROUPS}
                for entry in entries:
                    if not isinstance(entry, dict) or not isinstance(entry.get("keyword"), str):
                        raise ValueError("expected each call to have a keyword string")
                    source, line, column = (entry.get(field) for field in ("source", "line", "column"))
                    if (source is not None and not isinstance(source, str)
                            or any(value is not None and type(value) is not int for value in (line, column))):
                        raise ValueError("expected a source string and integer line and column when present")
                    reason, origin = (entry.get(field) for field in ("resolution_reason", "dynamic_origin"))
                    if any(value is not None and not isinstance(value, str) for value in (reason, origin)):
                        raise ValueError("expected string resolution reasons and dynamic origins when present")
                    keyword = entry["keyword"]
                    keys = {
                        "by_reason": (reason or "unspecified",),
                        "by_keyword": (keyword,),
                    }
                    if origin:
                        keys["by_dynamic_origin"] = (origin,)
                    if source and line is not None and column is not None:
                        keys["by_site"] = (source, line, column, keyword)
                    for name, key in keys.items():
                        calls[name][key] += 1
                        seen[name].add(key)
                for name, keys in seen.items():
                    tests[name].update(keys)
        except (OSError, ValueError) as error:
            raise ValueError(f"{path}: {error}") from error
        reports.append(report)

    totals = {field: sum(row[field] for row in reports)
              for field in ("test_records", "affected_tests", "unresolved_calls")}
    return {
        "reports_read": len(reports),
        **totals,
        "calls_without_site": totals["unresolved_calls"] - sum(calls["by_site"].values()),
        **{name: rank(fields, calls[name], tests[name]) for name, fields in GROUPS.items()},
        "by_report": sorted(reports, key=lambda row: (-row["affected_tests"], -row["unresolved_calls"], row["report"])),
    }


def write_summary(path, summary):
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = None
    try:
        with NamedTemporaryFile(mode="w", encoding="utf-8", dir=path.parent, delete=False) as stream:
            temporary = Path(stream.name)
            json.dump(summary, stream, ensure_ascii=False, indent=2)
            stream.write("\n")
        temporary.replace(path)
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reports", nargs="?", type=Path, default=Path("test_smells_logs"),
                        help="report directory (default: test_smells_logs)")
    parser.add_argument("--output", type=Path, help="output JSON (default: unresolved-call-summary.json in the report directory)")
    args = parser.parse_args()
    output = args.output or args.reports / "unresolved-call-summary.json"
    if is_report(output):
        parser.error("--output must use a different name from the unresolved-call reports")
    try:
        summary = summarize(args.reports)
        write_summary(output, summary)
    except (OSError, ValueError) as error:
        parser.exit(1, f"{error}\n")
    print(f"{summary['unresolved_calls']} unresolved calls in {summary['affected_tests']} of "
          f"{summary['test_records']} test records across {summary['reports_read']} reports.")
    print(f"Unresolved call summary: {output}")


if __name__ == "__main__":
    main()
