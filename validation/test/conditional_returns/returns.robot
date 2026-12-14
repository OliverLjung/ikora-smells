*** Settings ***
Library    Collections
*** Test Cases ***
List reverse slice dispatch
    @{x}    Create List    Wrong    Real Target
    @{y}    Evaluate    list(reversed($x))
    Run Keyword    ${y}[0]

Return keyword conditional by argument
    ${target}    Conditional Return    ${7}
    Run Keyword    ${target}

Nested return conditional
    ${target}    Outer Return    ${7}
    Run Keyword    ${target}

*** Keywords ***
Real Target
    No Operation
Conditional Return
    [Arguments]    ${x}
    IF    $x > 5
        RETURN    Real Target
    END
    RETURN    Wrong
Outer Return
    [Arguments]    ${x}
    ${value}    Conditional Return    ${x}
    RETURN    ${value}
