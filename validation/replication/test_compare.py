import csv
import gzip
import json
import unittest
from pathlib import Path

from compare import compare


def result(name, metrics=None, **extra):
    return {"file": "suite.robot", "name": name, "metrics": metrics or {}, **extra}


def corpus(*tests):
    return {"tests": tests, "diagnostics": []}


class ComparisonTest(unittest.TestCase):
    def test_audit_covers_every_difference_in_both_corpora(self):
        source = Path(__file__).resolve().parent
        with gzip.open(source / "reference-comparison.json.gz", "rt", encoding="utf-8") as file:
            study = json.load(file)["projects"]
        with gzip.open(source / "fixture-comparison.json.gz", "rt", encoding="utf-8") as file:
            fixtures = {name: result["comparison"] for name, result in json.load(file)["families"].items()}
        expected = {
            (corpus, name, *change["test"][:2], str(change["test"][2]) if len(change["test"]) == 3 else "",
             change["smell"]): change
            for corpus, projects in (("study", study), ("fixtures", fixtures))
            for name, result in projects.items() for change in result["changes"]
        }
        columns = ("Corpus", "Project", "Suite", "Test", "Declaration line", "Smell")
        with gzip.open(source / "all-differences-audit.csv.gz", "rt", newline="", encoding="utf-8") as file:
            for row in csv.DictReader(file):
                key = tuple(row[column] for column in columns)
                change = expected.pop(key)
                with self.subTest(key=key):
                    classification = "Count" if "count" in change else "Candidates" if "density" in change else "Location"
                    self.assertEqual(row["Category"], classification)
                    for field in ("count", "density"):
                        old, new = row[f"Upstream {field}"], row[f"Updated {field}"]
                        self.assertEqual(change.get(field), {"old": old, "new": new} if old != new else None)
                    for side in ("added", "removed"):
                        self.assertEqual(row[f"{side.title()} ranges"], "; ".join(
                            f"{path}:{line}:{column}-{end_line}:{end_column}"
                            for path, line, column, end_line, end_column in change.get("locations", {}).get(side, [])
                        ))
        self.assertEqual(expected, {})

    def test_audit_covers_every_zero_unresolved_difference(self):
        source = Path(__file__).resolve().parent
        with gzip.open(source / "reference-comparison.json.gz", "rt", encoding="utf-8") as file:
            projects = json.load(file)["projects"]
        expected = {
            (name, *change["test"], change["smell"]): change
            for name, result in projects.items()
            for change in result["upstream_zero_unresolved"]["changes"]
        }
        self.assertEqual(len(expected), 382)
        with (source / "zero-unresolved-audit.csv").open(newline="", encoding="utf-8") as file:
            for row in csv.DictReader(file):
                key = (row["Repository"], row["Suite"], row["Test"], row["Smell"])
                with self.subTest(key=key):
                    change = expected.pop(key)
                    self.assertEqual(row["Result"], "Expected")
                    for field in ("count", "density"):
                        before = row[f"Upstream {field}"]
                        after = row[f"Updated {field}"]
                        self.assertEqual(change.get(field), {"old": before, "new": after} if before != after else None)
                    for side in ("added", "removed"):
                        spans = change.get("locations", {}).get(side, [])
                        self.assertEqual(row[f"{side.title()} ranges"], "; ".join(
                            f"{path}:{line}:{column}-{end_line}:{end_column}"
                            for path, line, column, end_line, end_column in spans
                        ))
                    self.assertTrue(row["Explanation"])
                    self.assertTrue(row["Evidence"])
        self.assertEqual(expected, {})

    def test_saved_fixture_comparison_covers_all_declarations(self):
        source = Path(__file__).resolve().parent
        with gzip.open(source / "fixture-comparison.json.gz", "rt", encoding="utf-8") as file:
            fixtures = json.load(file)
        with gzip.open(source / "reference-comparison.json.gz", "rt", encoding="utf-8") as file:
            self.assertEqual(fixtures["candidate_jar_sha256"], json.load(file)["candidate_jar_sha256"])
        families = fixtures["families"].values()
        self.assertEqual(sum(family["declarations"] for family in families), 1738)
        for family in families:
            self.assertEqual(family["detector_errors"], {})
            self.assertEqual(family["export_failures"], {"old": 0, "new": 0})
            self.assertEqual(family["reported_tests"], {"old": family["declarations"], "new": family["declarations"]})
            self.assertEqual(family["robot_census"], {
                version: {"missing_declarations": [], "extra_tests": []}
                for version in ("old", "new")
            })
            self.assertEqual(family["comparison"]["summary"]["compared_metrics"], 19 * family["declarations"])

    def test_equal_names_in_one_file_match_by_declaration_line(self):
        metric = {"count": "1.0", "density": "1.0", "locations": []}
        changed = {**metric, "count": "2.0"}
        first = result("Verify", {"SMELL": metric}, line=11)
        second = result("Verify", {"SMELL": metric}, line=26)
        revised = result("Verify", {"SMELL": changed}, line=26)

        report = compare(corpus(first, second), corpus(revised, first))

        self.assertEqual(report["summary"]["compared_tests"], 2)
        self.assertEqual(report["changes"][0]["test"], ("suite.robot", "Verify", 26))

    def test_saved_study_covers_all_public_projects(self):
        source = Path(__file__).resolve().parent
        with (source / "projects.json").open(encoding="utf-8") as file:
            manifest = json.load(file)
        with gzip.open(source / "baseline.json.gz", "rt", encoding="utf-8") as file:
            baseline = json.load(file)
        with gzip.open(source / "reference-comparison.json.gz", "rt", encoding="utf-8") as file:
            report = json.load(file)
        projects = {p["name"]: p for p in manifest["projects"]}
        self.assertEqual(len(projects), 20)
        self.assertEqual(set(projects), set(baseline["projects"]))
        self.assertEqual(set(projects), set(report["projects"]))
        self.assertEqual(report["failures"], {})
        for name, project in projects.items():
            with self.subTest(project=name):
                self.assertEqual(baseline["projects"][name]["source"]["sha256"], project["source"]["sha256"])
                result = report["projects"][name]
                self.assertEqual(result["failures"], [])
                self.assertEqual(result["missing_metrics"], [])
                self.assertEqual(result["robot_census"]["new"]["missing_declarations"], [])
                self.assertEqual(result["summary"]["old_tests"], len(baseline["projects"][name]["tests"]))
                self.assertEqual(result["summary"]["matching_metrics"] + len(result["changes"]),
                                 result["summary"]["compared_metrics"])

    def test_zero_unresolved_group_uses_upstream_counts_and_common_tests(self):
        metric = {"count": "0.0", "density": "0.0", "locations": []}
        changed = {**metric, "count": "1.0"}
        old = corpus(
            result("Same", {"SMELL": metric}, unresolved_calls=0),
            result("Changed", {"SMELL": metric}, unresolved_calls=0),
            result("Unresolved", {"SMELL": metric}, unresolved_calls=1),
            result("Unknown", {"SMELL": metric}, unresolved_error="could not count"),
            result("Old only", {"SMELL": metric}, unresolved_calls=0),
        )
        new = corpus(
            result("Same", {"SMELL": metric}),
            result("Changed", {"SMELL": changed}),
            result("Unresolved", {"SMELL": changed}),
            result("Unknown", {"SMELL": changed}),
            result("New only", {"SMELL": changed}),
        )

        report = compare(old, new)
        group = report["upstream_zero_unresolved"]

        self.assertEqual(report["summary"]["compared_metrics"], 4)
        self.assertEqual(report["summary"]["changed_metrics"], 3)
        self.assertEqual(group["tests"], 2)
        self.assertEqual(group["matching_tests"], 1)
        self.assertEqual(group["compared_metrics"], 2)
        self.assertEqual(group["changed_metrics"], 1)
        self.assertEqual(group["unavailable_tests"], 1)
        self.assertEqual([x["test"][1] for x in group["changes"]], ["Changed"])

    def test_locations_preserve_duplicate_spans_and_ignore_order(self):
        first = ["resource.robot", 1, 0, 1, 7]
        second = ["resource.robot", 3, 0, 3, 9]
        before = {"count": "3.0", "density": "NaN", "locations": [first, second, first]}
        after = {**before, "locations": [first, first, second]}
        old = corpus(result("Test", {"SMELL": before}))
        same = compare(old, corpus(result("Test", {"SMELL": after})))
        self.assertEqual(same["summary"]["matching_metrics"], 1)

        after["locations"] = [second, first, second]
        changed = compare(old, corpus(result("Test", {"SMELL": after})))
        self.assertEqual(changed["changes"], [{
            "test": ("suite.robot", "Test"), "smell": "SMELL",
            "locations": {"removed": [tuple(first)], "added": [tuple(second)]},
        }])

    def test_missing_tests_metrics_and_failures_are_reported(self):
        metric = {"count": "0.0", "density": "NaN", "locations": []}
        old = corpus(result("Old"), result("Common", {"SMELL": metric}), result("Fails"))
        new = corpus(result("New"), result("Common"), result("Fails", error="test failed"))

        changes = compare(old, new)

        self.assertEqual(changes["only_in_old"], [("suite.robot", "Old")])
        self.assertEqual(changes["only_in_new"], [("suite.robot", "New")])
        self.assertEqual(changes["missing_metrics"], [{
            "test": ("suite.robot", "Common"), "smell": "SMELL", "present_in": "old",
        }])
        self.assertEqual(changes["failures"], [{
            "test": ("suite.robot", "Fails"), "old": None, "new": "test failed",
        }])
