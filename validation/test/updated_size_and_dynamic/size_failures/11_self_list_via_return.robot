*** Settings ***
Library    Collections
*** Test Cases ***
11_self_list_via_return
    @{a}    Create List
    Append To List    ${a}    ${a}
    ${value}    Identity    ${a}
    Inspect    ${value}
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
