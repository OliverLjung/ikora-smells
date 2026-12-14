*** Settings ***
*** Test Cases ***
M1 Run Keyword Static Name
    Run Keyword    Gizmo Step    a
M2 Run Keyword And Ignore Error Static Name
    ${r}    Run Keyword And Ignore Error    Gizmo Step    a
    Run Keyword And Continue On Failure    Gizmo Step    b
M3 Run Keyword Misspelled Control
    Run Keyword    Gizmo Stp    a
*** Keywords ***
Gizmo Step
    [Arguments]    @{args}
    No Operation
