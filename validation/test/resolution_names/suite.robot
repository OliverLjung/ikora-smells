*** Settings ***
*** Test Cases ***
L1 Upper Case Name
    GIZMO STEP    a
L2 Underscores And No Spaces
    gizmo_step    a
    gizmostep    b
L3 Hyphen Is Not Ignored Control
    gizmo-step    a
*** Keywords ***
Gizmo Step
    [Arguments]    @{args}
    No Operation
