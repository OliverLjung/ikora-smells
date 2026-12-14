*** Settings ***
Library    Collections
*** Test Cases ***
03_mutual_lists
    @{a}    Create List
    @{b}    Create List
    Append To List    ${a}    ${b}
    Append To List    ${b}    ${a}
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
