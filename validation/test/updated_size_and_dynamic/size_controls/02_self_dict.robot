*** Settings ***
Library    Collections
*** Test Cases ***
02_self_dict
    &{d}    Create Dictionary
    Set To Dictionary    ${d}    cycle=${d}
    Inspect    ${d}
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
