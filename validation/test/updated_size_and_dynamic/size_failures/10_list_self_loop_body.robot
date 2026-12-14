*** Settings ***
Library    Collections
*** Test Cases ***
10_list_self_loop_body
    @{a}    Create List
    Append To List    ${a}    ${a}
    FOR    ${x}    IN    ${a}
        Inspect    ${a}
    END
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
