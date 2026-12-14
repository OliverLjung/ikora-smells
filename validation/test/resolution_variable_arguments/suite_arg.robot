*** Settings ***
Variables         names_vars.py    b
*** Test Cases ***
W2 Python Variable File With Argument
    Run Keyword    ${NAME_A}
*** Keywords ***
Gizmo Step
    No Operation
