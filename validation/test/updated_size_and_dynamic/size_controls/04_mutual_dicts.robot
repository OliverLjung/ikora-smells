*** Settings ***
Library    Collections
*** Test Cases ***
04_mutual_dicts
    &{a}    Create Dictionary
    &{b}    Create Dictionary
    Set To Dictionary    ${a}    next=${b}
    Set To Dictionary    ${b}    next=${a}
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
