"""Exercise data-driven dispatch through the packaged workflow."""
import json
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
import unittest

import jpype
import pandas as pd
import test_smell_analysis as workflow


class NamedDispatchTest(unittest.TestCase):
    def test_plan_and_command_tables_report_no_dynamic_calls(self):
        workflow.initialize_java()
        with TemporaryDirectory() as directory:
            snapshot = Path(directory)
            (snapshot / "data.yaml").write_text(
                "BASE: {start: [Missing]}\nOVERRIDES: {start: [Target]}\n"
                "PLAN:\n  login:\n    - {keyword: Relay, args: {target: Target}}\n    - {keyword: Target}\n",
                encoding="utf-8")
            (snapshot / "suite.robot").write_text("""*** Settings ***
Library    Collections
Variables    data.yaml
*** Test Cases ***
Loop Lookup
    &{table}    Create Dictionary    a=Target    b=Target
    FOR    ${key}    IN    a    b
        ${name}    Get From Dictionary    ${table}    ${key}
        Run Keyword    ${name}
    END
Command
    ${table}    Evaluate    {**$BASE, **$OVERRIDES}
    ${parts}    Get From Dictionary    ${table}    start
    ${args}    Evaluate    $parts[1:]
    Run Keyword    ${parts}[0]    @{args}
Plan
    Execute    ${PLAN}[login]
*** Keywords ***
Execute
    [Arguments]    ${steps}
    FOR    ${idx}    ${step}    IN ENUMERATE    @{steps}
        ${name}    Evaluate    $step.get('keyword', '')
        ${args}    Evaluate    $step.get('args', {})
        Run Keyword    ${name}    &{args}
    END
Relay
    [Arguments]    ${target}
    Run Keyword    ${target}
Target
    No Operation
""", encoding="utf-8")
            tests = pd.DataFrame({"File_Path": "suite.robot", "Test_Name": ["Loop Lookup", "Command", "Plan"]})
            config = jpype.JClass("lu.uni.serval.ikora.core.BuildConfiguration")()
            config.setLibdocPython(sys.executable)
            prefix = snapshot / "report"
            result = workflow.run_smell_detector(snapshot, tests, prefix, config)
            self.assertEqual([], result["errors"])
            self.assertEqual(3, len(result["files"]))
            for file in result["files"]:
                self.assertEqual(0, file["tests"][0]["size"]["Size_Unresolved_Calls"])
            report = json.loads(prefix.with_suffix(".unresolved.json").read_text(encoding="utf-8"))
            self.assertEqual(3, len(report))
            self.assertTrue(all(not entry["calls"] for entry in report))
