*** Settings ***

*** Test Cases ***
P8 Helper Calls Itself Once Per Level Depth Twelve
    Walk    12    ProbeLeaf

*** Keywords ***
Walk
    [Arguments]    ${depth}    ${name}
    IF    ${depth} > 0
        Walk    ${depth - 1}    ${name}
    ELSE
        Run Keyword    ${name}
    END

Probe${tail}
    No Operation
