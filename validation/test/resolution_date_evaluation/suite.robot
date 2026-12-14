*** Settings ***
Library          Collections
Library          String
Variables        table.yaml

*** Test Cases ***
P1 Name Set Before Date And Replace
    ${kw}    Set Variable    Target Keyword A
    ${day}    Evaluate    datetime.date.today().isoformat()    modules=datetime
    ${cmd}    Replace String    cmd-DATE_TOKEN    DATE_TOKEN    ${day}
    Run Keyword    ${kw}

P2 Table Row Read Before Date And Replace
    ${parts}    Get From Dictionary    ${CMDS_A}    cmd-a
    ${day}    Evaluate    datetime.date.today().isoformat()    modules=datetime
    ${cmd}    Replace String    ${parts}[1]    arg    ${day}
    Run Keyword    ${parts}[0]

P3 Replaced Value Used As Name Control
    ${day}    Evaluate    datetime.date.today().isoformat()    modules=datetime
    ${cmd}    Replace String    cmd-DATE_TOKEN    DATE_TOKEN    ${day}
    Run Keyword    ${cmd}


*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
