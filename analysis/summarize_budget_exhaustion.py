#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Rank work-budget exhaustion across Ikora unresolved-call reports."""

import argparse
from collections import Counter
import json
from pathlib import Path
from tempfile import NamedTemporaryFile


def location(entry):
    source, line, column = (entry.get(field) for field in ("source", "line", "column"))
    if isinstance(source, str) and source and type(line) is int and type(column) is int:
        return source, line, column
    return None


def ranked_locations(counts):
    return [dict(source=source, line=line, column=column, affected_tests=count)
            for (source, line, column), count in sorted(counts.items(), key=lambda item: (-item[1], item[0]))]


def ranked_phases(counts):
    return [dict(phase=phase, affected_tests=count)
            for phase, count in sorted(counts.items(), key=lambda item: (-item[1], item[0]))]


def summarize(directory):
    paths = sorted(path for path in directory.iterdir() if path.is_file()
                   and (path.name == "unresolved.json" or path.name.endswith(".unresolved.json")))
    if not paths:
        raise ValueError(f"{directory}: no unresolved-call reports found")

    depleted_sites, unresolved_sites = Counter(), Counter()
    depleted_phases, charged_phases = Counter(), Counter()
    test_records = affected_tests = without_depletion_site = 0

    for path in paths:
        try:
            rows = json.loads(path.read_text(encoding="utf-8-sig"))
            if not isinstance(rows, list):
                raise ValueError("expected an array of test records")
            for row in rows:
                calls = row.get("calls")
                if not isinstance(calls, list):
                    raise ValueError("expected a list of unresolved calls for each test")
                test_records += 1
                exhausted = [call for call in calls if call.get("dynamic_origin") == "budget_exhausted"]
                if not exhausted:
                    continue
                affected_tests += 1
                unresolved = {location(call) for call in exhausted}
                unresolved.discard(None)
                unresolved_sites.update(unresolved)

                sites, depletion, charged = set(), set(), set()
                for call in exhausted:
                    chain = call.get("dynamic_chain") or []
                    if not isinstance(chain, list):
                        raise ValueError("expected a list of dynamic-chain entries")
                    for step in chain:
                        if step.get("reason") == "budget_depleted_here":
                            site = location(step)
                            if site is not None:
                                sites.add(site)
                            phase = step.get("phase")
                            if isinstance(phase, str) and phase:
                                depletion.add(phase)
                        if step.get("reason") == "budget_exhausted":
                            charged.update(phase for phase, units in step.get("workByPhase", {}).items()
                                           if type(units) is int and units > 0)
                without_depletion_site += not sites
                depleted_sites.update(sites)
                depleted_phases.update(depletion)
                charged_phases.update(charged)
        except (AttributeError, OSError, TypeError, ValueError) as error:
            raise ValueError(f"{path}: {error}") from error

    return {
        "reports_read": len(paths),
        "test_records": test_records,
        "affected_tests": affected_tests,
        "affected_tests_without_depletion_site": without_depletion_site,
        "depletion_sites": ranked_locations(depleted_sites),
        "depletion_phases": ranked_phases(depleted_phases),
        "charged_phases": ranked_phases(charged_phases),
        "unresolved_call_sites": ranked_locations(unresolved_sites),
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
    parser.add_argument("--output", type=Path, help="output JSON (default: budget-exhaustion-summary.json in the report directory)")
    args = parser.parse_args()
    output = args.output or args.reports / "budget-exhaustion-summary.json"
    if output.name == "unresolved.json" or output.name.endswith(".unresolved.json"):
        parser.error("--output must use a different name from the unresolved-call reports")
    try:
        summary = summarize(args.reports)
        write_summary(output, summary)
    except (OSError, ValueError) as error:
        parser.exit(1, f"{error}\n")
    print(f"{summary['affected_tests']} of {summary['test_records']} test records affected across "
          f"{summary['reports_read']} reports.")
    print(f"Budget exhaustion summary: {output}")


if __name__ == "__main__":
    main()
