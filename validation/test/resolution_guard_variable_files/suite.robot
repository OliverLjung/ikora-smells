*** Settings ***
Library      Collections
Variables    cmds.yaml
Variables    vars.py

*** Test Cases ***
Yaml Get From Dictionary
    ${parts}    Get From Dictionary    ${COMMANDS}    cmd-a
    Run Keyword    ${parts}[0]

Yaml Key From Argument
    Pick    cmd-b

Python Scalar
    Run Keyword    ${PY_KW}

*** Keywords ***
Pick
    [Arguments]    ${command}
    ${parts}    Get From Dictionary    ${COMMANDS}    ${command}
    Run Keyword    ${parts}[0]

Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
