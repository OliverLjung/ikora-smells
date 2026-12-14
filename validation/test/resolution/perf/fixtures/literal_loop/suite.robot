*** Settings ***
Library          Collections

*** Variables ***
@{MANY}    a1    a2    a3    a4    a5    a6    a7    a8    a9    a10    a11    a12    a13    a14    a15    a16    a17    a18    a19    a20
@{FEW}     a1    a2

*** Test Cases ***
L1 First Test Runs Literal Loop Helper
    Walk Items    ${MANY}

L2 Second Test Runs Literal Loop Helper
    Walk Items    ${MANY}

L3 Control Runs Literal Loop Helper With Two Items
    Walk Items    ${FEW}

*** Keywords ***
Walk Items
    [Arguments]    ${items}
    FOR    ${i}    IN    @{items}
        ${n}    Get Length    ${items}
        Append To List    ${items}    ${i}
        Log    ${n}
    END
