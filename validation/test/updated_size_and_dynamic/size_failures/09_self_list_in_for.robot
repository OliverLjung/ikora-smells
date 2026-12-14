*** Settings ***
Library    Collections
*** Test Cases ***
09_self_list_in_for
    @{a}    Create List
    Append To List    ${a}    ${a}
    FOR    ${x}    IN    ${a}
        Inspect    ${x}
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
