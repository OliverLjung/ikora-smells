*** Settings ***

*** Test Cases ***
P6 Helper Calls Itself Twice Per Level Depth Twelve
    Walk    12    ProbeLeaf

*** Keywords ***
Walk
    [Arguments]    ${depth}    ${name}
    IF    ${depth} > 0
        Walk    ${depth - 1}    ${name}
        Walk    ${depth - 1}    ${name}
    ELSE
        Run Keyword    ${name}
    END

Probe${tail}
    No Operation
