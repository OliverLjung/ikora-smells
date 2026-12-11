# SPDX-License-Identifier: Apache-2.0
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from analysis.summarize_budget_exhaustion import summarize


def call(line, origin="budget_exhausted", chain=None):
    entry = dict(source="suite.robot", line=line, column=4, dynamic_origin=origin)
    if chain is not None:
        entry["dynamic_chain"] = chain
    return entry


def trace(line, phase, **work):
    return [
        {"reason": "budget_exhausted", "workByPhase": work},
        {"reason": "enclosing_block", "source": "ignored.resource", "line": 2, "column": 4},
        {"reason": "analysis_work", "source": "ignored.resource", "line": 3, "column": 4, "phase": "recent"},
        {"reason": "budget_depleted_here", "source": "helper.resource", "line": line, "column": 4, "phase": phase},
    ]


class SummarizeBudgetExhaustionTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)

    def report(self, filename, *rows):
        (self.root / filename).write_text(json.dumps([
            {"test": name, "source": "suite.robot", "calls": calls} for name, calls in rows
        ]), encoding="utf-8")

    def test_ranks_each_location_and_phase_once_per_affected_test(self):
        loop = trace(8, "loop_rows", loop_rows=12, state_update=4, unused=0)
        scope = trace(9, "scope_effect_check", scope_effect_check=3, state_update=5)
        self.report("a.unresolved.json",
                    ("Shared", [call(21, chain=loop), call(22, chain=loop), call(21, chain=loop)]),
                    ("Other", [call(21, chain=scope)]), ("All good", []))
        self.report("b.unresolved.json", ("Shared", [call(21, chain=loop)]),
                    ("Legacy", [call(30, chain=[{"reason": "budget_exhausted"}])]),
                    ("Dynamic", [call(36, origin="unknown_input")]))
        (self.root / "a.unresolved-summary.json").write_text("ignored", encoding="utf-8")

        result = summarize(self.root)
        self.assertEqual((2, 6, 4, 1), tuple(result[key] for key in
            ("reports_read", "test_records", "affected_tests", "affected_tests_without_depletion_site")))
        self.assertEqual([("helper.resource", 8, 2), ("helper.resource", 9, 1)],
                         [(site["source"], site["line"], site["affected_tests"]) for site in result["depletion_sites"]])
        self.assertEqual([("loop_rows", 2), ("scope_effect_check", 1)],
                         [(row["phase"], row["affected_tests"]) for row in result["depletion_phases"]])
        self.assertEqual([("state_update", 3), ("loop_rows", 2), ("scope_effect_check", 1)],
                         [(row["phase"], row["affected_tests"]) for row in result["charged_phases"]])
        self.assertEqual([(21, 3), (22, 1), (30, 1)],
                         [(site["line"], site["affected_tests"]) for site in result["unresolved_call_sites"]])

    def test_standalone_cli_handles_plain_report_name_and_no_exhaustion(self):
        self.report("unresolved.json", ("Ordinary", [call(13, origin="undefined_variable")]))
        script = Path(__file__).resolve().parents[1] / "summarize_budget_exhaustion.py"
        run = subprocess.run([sys.executable, "-I", script, self.root], cwd=self.root, check=True,
                             text=True, capture_output=True)
        self.assertIn("0 of 1 test records affected", run.stdout)
        output = json.loads((self.root / "budget-exhaustion-summary.json").read_text(encoding="utf-8"))
        self.assertEqual([], output["depletion_sites"])

    def test_reports_malformed_input_with_filename(self):
        path = self.root / "broken.unresolved.json"
        path.write_text('{"not":"a list"}', encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "broken.unresolved.json.*array of test records"):
            summarize(self.root)
