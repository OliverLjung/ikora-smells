*** Settings ***
*** Variables ***
${FLAG}    ${True}
*** Test Cases ***
N1 Run Keyword If With Else
    Run Keyword If    ${FLAG}    Gizmo Step    a    ELSE    Other Step
N2 Run Keyword If With Else If And Else
    Run Keyword If    ${FLAG}    Gizmo Step    a    ELSE IF    not ${FLAG}    Other Step    ELSE    Gizmo Step    b
N3 Misspelled Name In Else Branch Control
    Run Keyword If    ${FLAG}    Gizmo Step    a    ELSE    Gizmo Stp
*** Keywords ***
Gizmo Step
    [Arguments]    @{args}
    No Operation
Other Step
    No Operation
