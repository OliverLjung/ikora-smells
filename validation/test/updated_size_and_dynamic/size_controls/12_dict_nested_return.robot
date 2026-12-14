*** Settings ***
Library    Collections
*** Test Cases ***
12_dict_nested_return
    &{a}    Create Dictionary
    Set To Dictionary    ${a}    cycle=${a}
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
