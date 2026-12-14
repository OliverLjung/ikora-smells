*** Settings ***
Library    Collections
*** Test Cases ***
14_recursive_list_copy
    @{a}    Create List
    Append To List    ${a}    ${a}
    ${b}    Copy List    ${a}
    Inspect    ${b}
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
