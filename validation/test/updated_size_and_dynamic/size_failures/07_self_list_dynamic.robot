*** Settings ***
Library    Collections
*** Test Cases ***
07_self_list_dynamic
    @{a}    Create List
    Append To List    ${a}    ${a}
    Run Keyword    Inspect    ${a}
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
