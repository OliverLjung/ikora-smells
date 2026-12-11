# SPDX-License-Identifier: Apache-2.0
"""Exercise work-budget provenance through the packaged workflow."""

import json
from pathlib import Path
import tempfile
import unittest

import jpype
import pandas as pd
import test_smell_analysis as workflow
from analysis.summarize_budget_exhaustion import summarize


class BudgetDiagnosticsTest(unittest.TestCase):
    def test_budget_diagnostics_keep_independent_input_origins_and_static_defects(self):
        workflow.initialize_java()
        system = jpype.JClass("java.lang.System")
        key = "ikora.analysis.workBudget"
        previous = system.getProperty(key)
        self.addCleanup(system.clearProperty if previous is None else system.setProperty,
                        *((key,) if previous is None else (key, previous)))
        system.setProperty(key, "4")
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            tests = {
                "Environment": "Get Environment Variable    IKORA_REPORT_INPUT",
                "Random": "Generate Random String    4",
                "Typo": "Set Variable    Typooo Keyword",
            }
            suite = "*** Settings ***\nLibrary    OperatingSystem\nLibrary    String\n*** Test Cases ***\n"
            for name, producer in tests.items():
                suite += name + "\n" + "    Normalize Path    directory/filename\n" * 12
                suite += f"    ${{target}}    {producer}\n    Run Keyword    ${{target}}\n"
            (root / "suite.robot").write_text(suite, encoding="utf-8")
            prefix = root / "report"
            selected = pd.DataFrame({"File_Path": ["suite.robot"] * len(tests), "Test_Name": list(tests)})
            output = workflow.run_smell_detector(root, selected, prefix)
            self.assertEqual([], output["errors"])
            rows = json.loads(prefix.with_suffix(".unresolved.json").read_text(encoding="utf-8"))
            for row, origin in zip(rows[:2], ("environment_value", "library_return")):
                call, = row["calls"]
                self.assertEqual(origin, call["dynamic_origin"])
                self.assertEqual("dynamic_target", call["resolution_reason"])
                self.assertEqual(origin, call["dynamic_chain"][0]["reason"])
                self.assertEqual(row["calls"][0]["line"] - 1, call["dynamic_chain"][0]["line"])
                self.assertTrue(any(link["reason"] == "budget_exhausted" for link in call["dynamic_chain"]))
            typo, = rows[2]["calls"]
            self.assertEqual(["Typooo Keyword"], typo["resolved_keywords"])
            self.assertNotEqual("analysis_limit", typo["resolution_reason"])
            counts = workflow.unresolved_buckets([rows[0]["calls"][0], {
                "resolution_reason": "analysis_limit", "dynamic_origin": "budget_exhausted"}])
            self.assertEqual(1, counts["Size_Unresolved_Calls_Dynamic"])
            self.assertEqual(1, counts["Size_Unresolved_Calls_Budget_Exhausted"])
            self.assertEqual(0, counts["Size_Unresolved_Calls_ToolGap"])
            self.assertEqual(2, sum(counts.values()))

    def test_recursive_scope_write_never_reuses_the_stale_keyword_name(self):
        workflow.initialize_java()
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "suite.robot").write_text(
                "*** Test Cases ***\nExample\n"
                "    ${target}=    Set Variable    Before\n"
                "    Recurse    ${3}\n    Run Keyword    ${target}\n"
                "*** Keywords ***\nRecurse\n    [Arguments]    ${remaining}\n"
                "    IF    $remaining > 0\n        Recurse    ${remaining - 1}\n"
                "    ELSE\n        Set Test Variable    \\${target}    After\n    END\n"
                "Before\n    Incorrect branch\nAfter\n    No Operation\n", encoding="utf-8")
            tests = pd.DataFrame({"File_Path": ["suite.robot"], "Test_Name": ["Example"]})
            prefix = root / "report"
            output = workflow.run_smell_detector(root, tests, prefix)
            self.assertEqual([], output["errors"])
            row, = json.loads(prefix.with_suffix(".unresolved.json").read_text(encoding="utf-8"))
            self.assertTrue(all((call["keyword"], call["resolution_reason"]) == ("${target}", "dynamic_target")
                                for call in row["calls"]), row["calls"])

    def test_literal_path_reads_in_ranges_do_not_replay_each_row(self):
        workflow.initialize_java()
        system = jpype.JClass("java.lang.System")
        key = "ikora.analysis.workBudget"
        previous = system.getProperty(key)
        self.addCleanup(system.clearProperty if previous is None else system.setProperty,
                        *((key,) if previous is None else (key, previous)))
        system.setProperty(key, "256")
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "suite.robot").write_text(
                "*** Settings ***\nLibrary    OperatingSystem\n*** Test Cases ***\nExample\n"
                "    FOR    ${row}    IN RANGE    16\n"
                + "        Normalize Path    directory/${row}\n" * 24
                + "    END\n    Run Keyword    Choice ${row}\n    Typooo Control\n"
                "*** Keywords ***\nChoice 15\n    No Operation\n", encoding="utf-8")
            tests = pd.DataFrame({"File_Path": ["suite.robot"], "Test_Name": ["Example"]})
            prefix = root / "report"
            output = workflow.run_smell_detector(root, tests, prefix)
            self.assertEqual([], output["errors"])
            row, = json.loads(prefix.with_suffix(".unresolved.json").read_text(encoding="utf-8"))
            self.assertEqual(["Typooo Control"], [call["keyword"] for call in row["calls"]])
            self.assertFalse(row["analysis_work"][0]["exhausted"])

    def test_literal_suffix_resolves_even_when_its_own_prefix_replay_exhausts_budget(self):
        workflow.initialize_java()
        system = jpype.JClass("java.lang.System")
        key = "ikora.analysis.workBudget"
        previous = system.getProperty(key)
        self.addCleanup(system.clearProperty if previous is None else system.setProperty,
                        *((key,) if previous is None else (key, previous)))
        system.setProperty(key, "4")
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "suite.robot").write_text(
                "*** Settings ***\nLibrary    OperatingSystem\n*** Test Cases ***\nExample\n"
                + "    Normalize Path    directory/filename\n" * 12
                + "    ${prefix}    Set Variable    tools\n"
                "    ${leaf}    Set Variable    done\n"
                "    Run Keyword    ${prefix}/${leaf}\n    Typooo Control\n"
                "*** Keywords ***\ntools/done\n    No Operation\n", encoding="utf-8")
            tests = pd.DataFrame({"File_Path": ["suite.robot"], "Test_Name": ["Example"]})
            prefix = root / "report"
            output = workflow.run_smell_detector(root, tests, prefix)
            self.assertEqual([], output["errors"])
            row, = json.loads(prefix.with_suffix(".unresolved.json").read_text(encoding="utf-8"))
            self.assertTrue(row["analysis_work"][0]["exhausted"])
            self.assertEqual(["Typooo Control"], [call["keyword"] for call in row["calls"]])

    def test_literal_library_effects_leave_budget_for_the_following_target(self):
        workflow.initialize_java()
        system = jpype.JClass("java.lang.System")
        key = "ikora.analysis.workBudget"
        previous = system.getProperty(key)
        self.addCleanup(system.clearProperty if previous is None else system.setProperty,
                        *((key,) if previous is None else (key, previous)))
        system.setProperty(key, "32")
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "suite.robot").write_text(
                "*** Settings ***\nLibrary    OperatingSystem\n*** Test Cases ***\nExample\n"
                "    ${prefix}    Set Variable    tools\n"
                + "    Normalize Path    directory/filename\n" * 12
                + "    Run Keyword    ${prefix}/done\n    Typooo Control\n"
                "*** Keywords ***\ntools/done\n    No Operation\n", encoding="utf-8")
            tests = pd.DataFrame({"File_Path": ["suite.robot"], "Test_Name": ["Example"]})
            prefix = root / "report"
            output = workflow.run_smell_detector(root, tests, prefix)
            self.assertEqual([], output["errors"])
            row, = json.loads(prefix.with_suffix(".unresolved.json").read_text(encoding="utf-8"))
            self.assertEqual(["Typooo Control"], [call["keyword"] for call in row["calls"]])
            self.assertLess(row["analysis_work"][0]["spent"], 32)

    def test_budget_chain_shows_the_charged_loop_and_its_caller(self):
        workflow.initialize_java()
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            snapshot = root / "repo"
            snapshot.mkdir()
            (snapshot / "suite.robot").write_text("""*** Settings ***
Resource    helper.resource
*** Test Cases ***
Example
    Relay
Control
    No Operation
""", encoding="utf-8")
            (snapshot / "helper.resource").write_text("""*** Keywords ***
Relay
    FOR    ${row}    IN RANGE    12
        ${target}    Set Variable    Chosen ${row}
        Run Keyword    ${target}
    END
Chosen ${index}
    No Operation
""", encoding="utf-8")
            tests = pd.DataFrame({"File_Path": ["suite.robot", "suite.robot"], "Test_Name": ["Example", "Control"]})
            system = jpype.JClass("java.lang.System")
            property_name = "ikora.analysis.workBudget"
            previous = system.getProperty(property_name)
            self.addCleanup(system.clearProperty if previous is None else system.setProperty,
                            *((property_name,) if previous is None else (property_name, previous)))

            def analyze(budget):
                system.setProperty(property_name, str(budget))
                prefix = root / str(budget)
                output = workflow.run_smell_detector(snapshot, tests, prefix)
                self.assertEqual([], output["errors"])
                rows = json.loads(prefix.with_suffix(".unresolved.json").read_text(encoding="utf-8"))
                self.assertEqual([], rows[1]["calls"])
                if budget == 4:
                    summary = json.loads(prefix.with_suffix(".unresolved-summary.json").read_text(encoding="utf-8"))
                    self.assertEqual("budget_exhausted", summary["assessment"])
                return rows[0]["calls"]

            rejected, = analyze(4)
            self.assertEqual("analysis_limit", rejected["resolution_reason"])
            self.assertEqual("budget_exhausted", rejected["assessment"])
            self.assertEqual("budget_exhausted", rejected["dynamic_origin"])
            chain = rejected["dynamic_chain"]
            self.assertEqual(4, chain[0]["workLimit"])
            self.assertEqual({"loop_rows": 4}, chain[0]["workByPhase"])
            consumer, = [step for step in chain if step["reason"] == "largest_budget_consumer"]
            self.assertEqual(("for", "helper.resource", 3, 4),
                             tuple(consumer[field] for field in ("statementKind", "source", "line", "workSpent")))
            self.assertEqual({"statementKind": "call", "reason": "keyword_invocation",
                              "source": "suite.robot", "line": 5, "column": 4}, chain[1])
            self.assertEqual({
                "statementKind": "for", "reason": "budget_depleted_here", "source": "helper.resource",
                "line": 3, "column": 4, "phase": "loop_rows", "remainingBefore": 4,
                "requestedWork": 12, "chargeAccepted": False,
            }, chain[-1])

            exhausted, = analyze(23)
            chain = exhausted["dynamic_chain"]
            self.assertEqual(23, sum(chain[0]["workByPhase"].values()))
            self.assertIn("state_update", chain[0]["workByPhase"])
            self.assertTrue(any(step["reason"] == "enclosing_block" and step["line"] == 3 for step in chain))
            recent = [step for step in chain if "requestedWork" in step]
            self.assertEqual(8, len(recent))
            self.assertEqual(sorted((step["remainingBefore"] for step in recent), reverse=True),
                             [step["remainingBefore"] for step in recent])
            self.assertEqual("budget_depleted_here", recent[-1]["reason"])
            self.assertTrue(recent[-1]["chargeAccepted"])
            self.assertEqual([], analyze(100_000))
            summary = summarize(root)
            self.assertEqual(2, summary["affected_tests"])
            self.assertEqual([{"source": "helper.resource", "line": 5, "column": 23, "affected_tests": 2}],
                             summary["unresolved_call_sites"])
            self.assertEqual({"loop_rows": 1, "state_update": 1},
                             {row["phase"]: row["affected_tests"] for row in summary["depletion_phases"]})
