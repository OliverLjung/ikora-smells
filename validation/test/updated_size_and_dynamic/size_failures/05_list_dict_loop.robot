*** Settings ***
Library    Collections
*** Test Cases ***
05_list_dict_loop
    @{a}    Create List
    &{b}    Create Dictionary    list=${a}
    Append To List    ${a}    ${b}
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
