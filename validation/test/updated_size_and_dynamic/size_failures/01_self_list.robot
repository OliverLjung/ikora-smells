*** Settings ***
Library    Collections
*** Test Cases ***
01_self_list
    @{items}    Create List
    Append To List    ${items}    ${items}
    Inspect    ${items}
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
