*** Settings ***
Library    Collections
*** Test Cases ***
08_self_dict_named
    &{a}    Create Dictionary
    Set To Dictionary    ${a}    cycle=${a}
    Inspect    value=${a}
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
