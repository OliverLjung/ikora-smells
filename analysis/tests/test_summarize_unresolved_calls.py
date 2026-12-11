# SPDX-License-Identifier: Apache-2.0
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from analysis.summarize_unresolved_calls import summarize


class SummarizeUnresolvedCallsTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)

    def report(self, filename, *tests):
        (self.root / filename).write_text(json.dumps([
            dict(test=name, source="suite.robot", calls=calls) for name, calls in tests
        ]), encoding="utf-8-sig")

    def test_counts_calls_and_test_records_across_reports(self):
        dynamic = dict(source="shared.resource", line=10, column=4, keyword="${target}",
                       resolution_reason="dynamic_target", dynamic_origin="budget_exhausted")
        missing = dict(source="suite.robot", line=8, column=4, keyword="Missing Keyword",
                       resolution_reason="defined_in_unimported_library")
        self.report("a.unresolved.json", ("Shared", [dynamic, dynamic, missing]), ("Clean", []))
        self.report("b.unresolved.json", ("Shared", [dynamic]), ("Other", [missing]))
        (self.root / "a.unresolved-summary.json").write_text("ignored", encoding="utf-8")

        result = summarize(self.root)
        self.assertEqual((2, 4, 3, 5), tuple(result[key] for key in
                         ("reports_read", "test_records", "affected_tests", "unresolved_calls")))
        self.assertEqual([
            dict(resolution_reason="dynamic_target", unresolved_calls=3, affected_tests=2),
            dict(resolution_reason="defined_in_unimported_library", unresolved_calls=2, affected_tests=2),
        ], result["by_reason"])
        self.assertEqual([dict(dynamic_origin="budget_exhausted", unresolved_calls=3, affected_tests=2)],
                         result["by_dynamic_origin"])
        self.assertEqual(["${target}", "Missing Keyword"], [row["keyword"] for row in result["by_keyword"]])
        self.assertEqual(["shared.resource", "suite.robot"], [row["source"] for row in result["by_site"]])
        self.assertEqual(["b.unresolved.json", "a.unresolved.json"], [row["report"] for row in result["by_report"]])

    def test_standalone_cli_reads_older_reports_and_protects_input(self):
        self.report("unresolved.json", ("Legacy", [dict(keyword="Old Keyword")]))
        script = Path(__file__).resolve().parents[1] / "summarize_unresolved_calls.py"
        command = [sys.executable, "-I", script, self.root]
        run = subprocess.run(command, cwd=self.root, check=True, text=True, capture_output=True)
        self.assertIn("1 unresolved calls in 1 of 1 test records", run.stdout)
        output = json.loads((self.root / "unresolved-call-summary.json").read_text(encoding="utf-8"))
        self.assertEqual(1, output["calls_without_site"])
        self.assertEqual([], output["by_site"])
        self.assertEqual("unspecified", output["by_reason"][0]["resolution_reason"])
        source = self.root / "unresolved.json"
        original = source.read_bytes()
        rejected = subprocess.run([*command, "--output", source], text=True, capture_output=True)
        self.assertNotEqual(0, rejected.returncode)
        self.assertEqual(original, source.read_bytes())

    def test_clear_errors_for_empty_directory_and_malformed_report(self):
        with self.assertRaisesRegex(ValueError, "no unresolved-call reports"):
            summarize(self.root)
        self.report("broken.unresolved.json", ("Broken", [None]))
        with self.assertRaisesRegex(ValueError, "broken.unresolved.json.*keyword string"):
            summarize(self.root)
