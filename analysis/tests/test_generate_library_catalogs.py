# SPDX-License-Identifier: Apache-2.0
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from analysis.generate_library_catalogs import generate


class GenerateLibraryCatalogsTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.reports = self.root / "reports"
        self.catalogs = self.root / "library-catalogs"
        self.reports.mkdir()

    def report(self, commit, libraries, tests=None):
        (self.reports / f"{commit}.classification-coverage.json").write_text(json.dumps({
            "libraries": {library: {"unknown_keywords": names} for library, names in libraries.items()},
            **({"tests": tests} if tests is not None else {}),
        }), encoding="utf-8")

    def test_merges_reports_without_replacing_reviewed_types_or_rewriting_unchanged_files(self):
        self.catalogs.mkdir()
        catalog = self.catalogs / "custom-catalog.json"
        catalog.write_text(json.dumps({
            "library": "company.DeviceLibrary",
            "keywords": {"verify_state": "ASSERTION", "Pending": "UNKNOWN"},
        }), encoding="utf-8")
        self.report("a", {"company.DeviceLibrary": ["Verify State", "New Keyword"], "BuiltIn": []})
        self.report("b", {"company.DeviceLibrary": ["new_keyword", "Other Name"]})
        self.assertEqual((1, 2), generate(self.reports, self.catalogs))
        self.assertEqual({
            "library": "company.DeviceLibrary",
            "keywords": {"verify_state": "ASSERTION", "Pending": "UNKNOWN",
                         "New Keyword": "UNKNOWN", "Other Name": "UNKNOWN"},
        }, json.loads(catalog.read_text(encoding="utf-8")))
        stamp = catalog.stat().st_mtime_ns
        self.assertEqual((0, 0), generate(self.reports, self.catalogs))
        self.assertEqual(stamp, catalog.stat().st_mtime_ns)
        self.assertEqual([catalog], list(self.catalogs.glob("*-catalog.json")))

    def test_cli_runs_outside_checkout_without_ikora_and_keeps_colliding_library_names_distinct(self):
        self.report("a", {"a/Devices.py": ["One"], "a-Devices.py": ["Two"], "A-Devices.py": ["Three"]})
        script = Path(__file__).resolve().parents[1] / "generate_library_catalogs.py"
        run = subprocess.run([sys.executable, "-I", script, self.reports, "--output-dir", self.catalogs],
                             cwd=self.root, check=True, capture_output=True, text=True)
        self.assertIn("Added 3 UNKNOWN keywords across 3 catalogs.", run.stdout)
        files = list(self.catalogs.glob("*-catalog.json"))
        self.assertEqual(3, len({path.name.casefold() for path in files}))
        data = [json.loads(path.read_text(encoding="utf-8")) for path in files]
        self.assertEqual({"a/Devices.py": {"One": "UNKNOWN"}, "a-Devices.py": {"Two": "UNKNOWN"},
                          "A-Devices.py": {"Three": "UNKNOWN"}},
                         {catalog["library"]: catalog["keywords"] for catalog in data})

    def test_summary_ranks_distinct_tests_and_sites_across_commits(self):
        def test(name, version, *calls):
            return {"test": name, "version": version, "source": "suite.robot", "libraries": {
                "Devices": {"unknown_calls": [
                    {"source": "common.resource", "line": line, "column": 4, "keyword": keyword}
                    for keyword, line in calls
                ]},
            }}

        shared = ("Verify Device", 6)
        self.report("a", {"Devices": ["Verify Device", "Configure", "Inspect"]}, [
            test("First", "1", shared, shared, ("Configure", 9), ("Configure", 10), ("Inspect", 22)),
            test("First", "1", shared),
            test("First", "2", shared, ("Inspect", 22)),
            test("Second", "1", shared),
        ])
        self.report("b", {"Devices": ["verify_device"]}, [test("First", "1", ("verify_device", 6))])
        self.assertEqual((1, 3), generate(self.reports, self.catalogs))
        path = self.catalogs / "unknown-keyword-summary.json"
        records = json.loads(path.read_text(encoding="utf-8"))["keywords"]
        self.assertEqual([("Verify Device", 2, 4), ("Inspect", 1, 2), ("Configure", 2, 1)],
                         [(row["keyword"], row["call_sites"], row["tests"]) for row in records])
        self.assertTrue(all(row["library"] == "Devices" and row["catalog_type"] == "UNKNOWN" for row in records))

    def test_summary_marks_counts_unavailable_and_shows_existing_reviewed_type(self):
        self.catalogs.mkdir()
        (self.catalogs / "Devices-catalog.json").write_text(json.dumps({
            "library": "Devices", "keywords": {"verify_device": "ASSERTION"},
        }), encoding="utf-8")
        self.report("a", {"Devices": ["Verify Device"]})
        self.assertEqual((0, 0), generate(self.reports, self.catalogs))
        records = json.loads((self.catalogs / "unknown-keyword-summary.json").read_text(encoding="utf-8"))["keywords"]
        self.assertEqual([{"library": "Devices", "keyword": "verify_device",
                           "call_sites": None, "tests": None, "catalog_type": "ASSERTION"}], records)

    def test_rejects_bad_reports_and_duplicate_library_catalogs_before_writing(self):
        with self.assertRaisesRegex(ValueError, "no classification coverage reports found"):
            generate(self.reports, self.catalogs)
        self.report("a", {"Devices": ["Keyword"]})
        self.report("b", {"Another": "bad"})
        with self.assertRaisesRegex(ValueError, "invalid UNKNOWN keyword summary"):
            generate(self.reports, self.catalogs)
        self.assertFalse(self.catalogs.exists())
        self.report("b", {})
        self.catalogs.mkdir()
        contents = '{"library":"Devices","keywords":{}}'
        for name in ("one", "two"):
            (self.catalogs / f"{name}-catalog.json").write_text(contents, encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "duplicate catalog"):
            generate(self.reports, self.catalogs)
        self.assertTrue(all(path.read_text(encoding="utf-8") == contents for path in self.catalogs.iterdir()))
