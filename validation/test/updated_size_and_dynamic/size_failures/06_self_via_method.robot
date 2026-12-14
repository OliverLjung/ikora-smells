*** Settings ***
Library    Collections
*** Test Cases ***
06_self_via_method
    @{a}    Create List
    Call Method    ${a}    append    ${a}
    Inspect    ${a}
*** Keywords ***
Inspect
    [Arguments]    ${value}
    ${n}    Get Length    ${value}
    Should Be True    $n >= 0
Identity
    [Arguments]    ${value}
    RETURN    ${value}
Inspect Named
    [Arguments]    &{options}
    No Operation
