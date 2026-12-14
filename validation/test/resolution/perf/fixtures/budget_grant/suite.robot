*** Settings ***

*** Variables ***
@{MID}     d1    d2    d3    d4    d5    d6    d7    d8    d9    d10    d11    d12
@{TWO}     d1    d2

*** Test Cases ***
G1 Test Needs More Than Initial Budget
    Grow Name    Probe    ${MID}

G2 Twin Needs More Than Initial Budget
    Grow Name    Probe    ${MID}

G3 Control Stays Within Initial Budget
    Grow Name    Probe    ${TWO}

*** Keywords ***
Grow Name
    [Arguments]    ${prefix}    ${items}
    FOR    ${i}    IN    @{items}
        FOR    ${j}    IN    @{items}
            FOR    ${k}    IN    @{items}
                ${name}    Catenate    SEPARATOR=    ${prefix}    ${i}    ${j}    ${k}
                Run Keyword    ${name}
            END
        END
    END

Probe${tail}
    No Operation
