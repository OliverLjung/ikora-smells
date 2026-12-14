*** Settings ***

*** Variables ***
&{CFG}       ctx=a
${CLIENT}    ${{dict()}}

*** Test Cases ***
S1 Reset Helper In Nested Loop
    FOR    ${i}    IN RANGE    12
        FOR    ${j}    IN RANGE    12
            Switch Ctx    ${i}
        END
    END
    Log    after

S2 Reset Helper In Nested Loop Twin
    FOR    ${i}    IN RANGE    12
        FOR    ${j}    IN RANGE    12
            Switch Ctx    ${i}
        END
    END
    Log    after

S3 Reset Helper Twice Control
    Switch Ctx    a
    Switch Ctx    b
    Log    after

*** Keywords ***
Switch Ctx
    [Arguments]    ${name}
    Call Method    ${CLIENT}    clear
    Set To Dictionary    ${CFG}    ctx=${name}
    Set Suite Variable    ${ACTIVE}    ${name}
