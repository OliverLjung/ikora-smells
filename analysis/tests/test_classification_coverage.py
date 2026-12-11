# SPDX-License-Identifier: Apache-2.0
"""Check resolved library classifications through the workflow and standalone JAR."""
import hashlib
import json
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import jpype
import pandas as pd
import test_smell_analysis as workflow
from analysis.generate_library_catalogs import generate


class ClassificationCoverageTest(unittest.TestCase):
    def test_reports_distinct_resolved_unknown_sites_by_test_and_library(self):
        workflow.initialize_java()
        with TemporaryDirectory() as directory:
            snapshot = Path(directory)
            (snapshot / "Primary.py").write_text("def verify_device_state():\n    assert True\n", encoding="utf-8")
            (snapshot / "Secondary.py").write_text("def sample(): pass\n", encoding="utf-8")
            (snapshot / "suite.robot").write_text("""*** Settings ***
Library    Primary.py    AS    Checks
Library    Secondary.py
*** Test Cases ***
Repeated
    FOR    ${index}    IN RANGE    3
        Shared
    END
    Secondary.Sample
    Should Be True    ${TRUE}
Second
    Shared
    Undefined Keyword
Classified Only
    No Operation
*** Keywords ***
Shared
    Checks.Verify Device State
""", encoding="utf-8")
            names = ["Repeated", "Second", "Classified Only", "Absent"]
            tests = pd.DataFrame({"File_Path": "suite.robot", "Test_Name": names, "Test_Version": ["01", "02", "03", "04"]})
            config = jpype.JClass("lu.uni.serval.ikora.core.BuildConfiguration")()
            config.setLibdocPython(sys.executable)
            config.setLibdocCacheDirectory(jpype.JClass("java.io.File")(str(snapshot / "cache")))
            prefix = snapshot / "commit"
            output = workflow.run_smell_detector(snapshot, tests, prefix, config)
            self.assertEqual(["Absent"], [error["name"] for error in output["errors"]])
            report = json.loads(prefix.with_suffix(".classification-coverage.json").read_text(encoding="utf-8"))
            self.assertEqual(3, report["tests_with_coverage"])
            self.assertEqual(1, report["tests_without_coverage"])
            repeated, second, classified, absent = report["tests"]
            self.assertEqual("01", repeated["version"])
            self.assertEqual("unavailable", absent["status"])
            self.assertNotIn("unknown_sites", absent)
            self.assertEqual(0, classified["unknown_sites"])
            self.assertEqual(1, classified["resolved_sites"])
            self.assertEqual(2, repeated["unknown_sites"])
            self.assertEqual(3, repeated["resolved_sites"])
            self.assertEqual(1, second["unknown_sites"])
            primary = report["libraries"]["Primary.py"]
            self.assertEqual({
                "resolved_test_sites": 2, "unknown_test_sites": 2,
                "tests_with_unknown_sites": 2, "unknown_keywords": ["Verify Device State"],
            }, primary)
            first_site, = repeated["libraries"]["Primary.py"]["unknown_calls"]
            self.assertEqual("suite.robot", first_site["source"])
            self.assertEqual(18, first_site["line"])
            self.assertEqual("Verify Device State", first_site["keyword"])
            self.assertEqual([first_site], second["libraries"]["Primary.py"]["unknown_calls"])
            self.assertEqual(["Sample"], report["libraries"]["Secondary.py"]["unknown_keywords"])
            catalogs = snapshot / "library-catalogs"
            self.assertEqual((2, 2), generate(snapshot, catalogs))
            primary_catalog = json.loads((catalogs / "Primary.py-catalog.json").read_text(encoding="utf-8"))
            self.assertEqual({"library": "Primary.py", "keywords": {"Verify Device State": "UNKNOWN"}}, primary_catalog)
            summary = json.loads((catalogs / "unknown-keyword-summary.json").read_text(encoding="utf-8"))
            self.assertEqual({"library": "Primary.py", "keyword": "Verify Device State",
                              "call_sites": 1, "tests": 2, "catalog_type": "UNKNOWN"}, summary["keywords"][0])

            unresolved = json.loads(prefix.with_suffix(".unresolved.json").read_text(encoding="utf-8"))
            self.assertEqual([[], ["Undefined Keyword"], []],
                             [[call["keyword"] for call in row["calls"]] for row in unresolved])
            sizes = [group["tests"][0]["size"] for group in output["files"]]
            self.assertEqual([2, 1, 0], [size["Classification_Unknown_Library_Call_Sites"] for size in sizes])
            self.assertEqual([0, 1, 0], [size["Size_Unresolved_Calls"] for size in sizes])

    def test_reviewed_types_apply_to_discovered_imports_and_warm_libdoc(self):
        workflow.initialize_java()
        with TemporaryDirectory() as directory:
            root = Path(directory)
            snapshot = root / "snapshot"
            snapshot.mkdir()
            for package in ("reviewed", "unreviewed"):
                library = snapshot / package / "Devices.py"
                library.parent.mkdir()
                library.write_text("def verify_device_state(required): assert required\n", encoding="utf-8")
            (snapshot / "Installed.py").write_text("def verify_package(): assert True\n", encoding="utf-8")
            (snapshot / "suite.robot").write_text("""*** Settings ***
Library    reviewed/Devices.py    AS    Checks
Library    unreviewed/Devices.py    AS    Other
Library    Installed
*** Test Cases ***
Reviewed
    Checks.Verify Device State    ready
Unreviewed
    Other.Verify Device State    ready
Module
    Installed.Verify Package
Wrong Arity
    Checks.Verify Device State
Invented
    Checks.Fabricated Keyword
""", encoding="utf-8")
            names = ["Reviewed", "Unreviewed", "Module", "Wrong Arity", "Invented"]
            tests = pd.DataFrame({"File_Path": "suite.robot", "Test_Name": names})
            config = jpype.JClass("lu.uni.serval.ikora.core.BuildConfiguration")()
            config.setLibdocPython(sys.executable)
            config.setLibdocCacheDirectory(jpype.JClass("java.io.File")(str(snapshot / "cache")))
            prefix = root / "commit"
            catalogs = root / "library-catalogs"
            catalogs.mkdir()
            types = catalogs / "Devices-catalog.json"
            module = catalogs / "Installed-catalog.json"
            module.write_text(json.dumps({
                "library": "Installed", "keywords": {"Verify Package": "ASSERTION"},
            }), encoding="utf-8")
            (catalogs / "notes.json").write_text("ignored notes", encoding="utf-8")

            def analyze(kind):
                types.write_text(json.dumps({
                    "library": "reviewed/Devices.py",
                    "keywords": {"verify_device_STATE": kind, "Fabricated Keyword": "ASSERTION"},
                }), encoding="utf-8")
                with patch.dict(workflow.os.environ, {"IKORA_LIBRARY_CATALOGS_DIR": str(catalogs)}):
                    output = workflow.run_smell_detector(snapshot, tests, prefix, config)
                self.assertEqual([], output["errors"])
                results = {row["name"]: row for group in output["files"] for row in group["tests"]}
                metadata = json.loads(prefix.with_suffix(".libraries.json").read_text(encoding="utf-8"))
                self.assertEqual({
                    path.name: hashlib.sha256(path.read_bytes()).hexdigest() for path in (module, types)
                }, metadata["reviewedCatalogSha256"])
                return results, metadata["libraries"]

            results, libraries = analyze("ASSERTION")
            self.assertEqual(0, results["Reviewed"]["metrics"]["MISSING_ASSERTION"]["count"])
            self.assertEqual(0, results["Reviewed"]["size"]["Classification_Unknown_Library_Call_Sites"])
            self.assertEqual(1, results["Unreviewed"]["metrics"]["MISSING_ASSERTION"]["count"])
            self.assertEqual(1, results["Unreviewed"]["size"]["Classification_Unknown_Library_Call_Sites"])
            self.assertEqual(0, results["Module"]["metrics"]["MISSING_ASSERTION"]["count"])
            self.assertEqual(1, results["Invented"]["size"]["Size_Unresolved_Calls"])
            build_report = prefix.with_suffix(".build.json").read_text(encoding="utf-8")
            self.assertIn("Missing required argument: required", build_report)
            reviewed, = [row for row in libraries if row.get("alias") == "Checks"]
            self.assertEqual(["Verify Device State"], reviewed["reviewedClassifications"])
            self.assertEqual("generated", reviewed["status"])

            results, libraries = analyze("ACTION")
            self.assertEqual(1, results["Reviewed"]["metrics"]["MISSING_ASSERTION"]["count"])
            cached, = [row for row in libraries if row.get("alias") == "Checks"]
            self.assertEqual("cache_hit", cached["status"])
            self.assertEqual(reviewed["cacheKey"], cached["cacheKey"])

    def test_rejects_duplicate_normalized_keyword_types(self):
        workflow.initialize_java()
        with TemporaryDirectory() as directory:
            project = Path(directory)
            suite = project / "suite.robot"
            suite.write_text("*** Test Cases ***\nExample\n    No Operation\n", encoding="utf-8")
            catalogs = project / "library-catalogs"
            catalogs.mkdir()
            types = catalogs / "Devices-catalog.json"
            types.write_text('{"library":"Devices","keywords":{"Verify Device":"ASSERTION","verify_device":"ACTION"}}',
                             encoding="utf-8")
            config = jpype.JClass("lu.uni.serval.ikora.core.BuildConfiguration")()
            with patch.dict(workflow.os.environ, {"IKORA_LIBRARY_CATALOGS_DIR": str(catalogs)}):
                with self.assertRaisesRegex(jpype.JException, "Duplicate normalized keyword"):
                    workflow.run_smell_detector(project, pd.DataFrame({
                        "File_Path": ["suite.robot"], "Test_Name": ["Example"],
                    }), project / "report", config)


    def test_default_catalog_directory_is_optional(self):
        with TemporaryDirectory() as directory:
            catalogs = Path(directory) / "library-catalogs"
            with patch.dict(workflow.os.environ, {"IKORA_LIBRARY_CATALOGS_DIR": ""}), patch.object(
                    workflow, "analysis_path", return_value=catalogs) as lookup:
                self.assertIsNone(workflow.library_catalogs_directory())
                catalogs.mkdir()
                self.assertEqual(catalogs.resolve(), workflow.library_catalogs_directory())
                lookup.assert_called_with("library-catalogs")

    def test_completed_commit_identity_changes_with_catalog_contents(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            catalogs = root / "library-catalogs"
            catalogs.mkdir()
            types = catalogs / "Devices-catalog.json"
            with patch.dict(workflow.os.environ, {"IKORA_LIBRARY_CATALOGS_DIR": str(catalogs)}):
                def identity():
                    return workflow.checkpoints.identity(root, root / "ikora.jar", [], "", {}, None,
                                                         catalog_directory=workflow.library_catalogs_directory())
                before = identity()
                types.write_text('{"library":"Devices","keywords":{"Verify Device":"ASSERTION"}}', encoding="utf-8")
                with_catalog = identity()
                self.assertNotEqual(before, with_catalog)
                types.write_text('{"library":"Devices","keywords":{"Verify Device":"ACTION"}}', encoding="utf-8")
                self.assertNotEqual(with_catalog, identity())
