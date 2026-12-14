*** Settings ***

*** Variables ***
@{BIG}      a1    a2    a3    a4    a5    a6    a7    a8    a9    a10    a11    a12    a13
...         a14    a15    a16    a17    a18    a19    a20    a21    a22    a23    a24    a25
@{SMALL}    a1    a2    a3

*** Test Cases ***
Q1 First Test Reaches Shared Helper With Large List
    Resolve Name    Probe    ${BIG}

Q2 Second Test Reaches Same Helper With Large List
    Resolve Name    Probe    ${BIG}

Q3 Control Reaches Same Helper With Small List
    Resolve Name    Probe    ${SMALL}

*** Keywords ***
Resolve Name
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
