*** Settings ***
Variables         names_vars.py
*** Test Cases ***
W1 Python Variable File Without Arguments
    Run Keyword    ${NAME_A}
*** Keywords ***
Gizmo Step
    No Operation
