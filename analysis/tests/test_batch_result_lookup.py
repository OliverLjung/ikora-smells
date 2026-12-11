# SPDX-License-Identifier: Apache-2.0
"""Verify batch result indexing preserves test identity and error handling."""

from pathlib import Path
import tempfile
import unittest
import pandas as pd

import test_smell_analysis as workflow


class BatchResultLookupTest(unittest.TestCase):
    def test_java_lookup_matches_normalized_test_name_and_keeps_csv_spelling(self):
        workflow.initialize_java()
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "suite.robot").write_text("*** Test Cases ***\nOne Example\n    No Operation\n", encoding="utf-8")
            selection = pd.DataFrame({"File_Path": ["suite.robot"], "Test_Name": ["ONE_example"]})
            result = workflow.run_smell_detector(root, selection, root / "report")
            self.assertEqual([], result["errors"])
            self.assertEqual("ONE_example", result["files"][0]["tests"][0]["name"])

    def test_same_test_name_in_different_suites_and_duplicate_results(self):
        with tempfile.TemporaryDirectory() as directory:
            first = Path(directory) / "first.robot"
            second = Path(directory) / "second.robot"

            def result(path, count):
                return {
                    "sourcePath": str(path), "name": "Example",
                    "smells": [{"sourcePath": str(path)}],
                    "metrics": {name: {"count": count, "density": count} for name in workflow.TEST_SMELLS},
                    "size": dict.fromkeys(workflow.SIZE_COLUMNS + workflow.CLASSIFICATION_COLUMNS, 0),
                }

            left, right = result(first, 1), result(second, 2)
            output = {"errors": [], "files": [{"tests": [left, right]}]}
            indexed = workflow.index_smell_results(output)
            self.assertEqual(1, workflow.parse_test_smells(output, first, "Example", indexed)[0])
            self.assertEqual(2, workflow.parse_test_smells(output, second, "Example", indexed)[0])

            output["files"][0]["tests"].append(left)
            with self.assertRaisesRegex(ValueError, "got 2"):
                workflow.parse_test_smells(output, first, "Example", workflow.index_smell_results(output))
            output["errors"].append({"sourcePath": str(first), "name": "Example",
                                     "type": "Error", "message": "failed check"})
            with self.assertRaisesRegex(ValueError, "Error: failed check"):
                workflow.parse_test_smells(output, first, "Example", workflow.index_smell_results(output))
