*** Settings ***
Library    Collections
*** Test Cases ***
13_circular_dict_expand
    &{a}    Create Dictionary
    Set To Dictionary    ${a}    cycle=${a}
    Inspect Named    &{a}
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
