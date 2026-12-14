*** Settings ***
Resource         res_three.resource

*** Keywords ***
Helper Two
    [Arguments]    ${kind}    ${id}
    IF    '${id}' != ''
        Helper Three    ${kind}    ${id}
    END

Handle ${kind} Item ${id}
    Log    ${kind} ${id}

Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
