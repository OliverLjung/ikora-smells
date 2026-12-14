*** Settings ***

*** Variables ***
@{MEDIUM}    b1    b2    b3    b4    b5    b6    b7    b8
@{TINY}      b1    b2

*** Test Cases ***
S1 First Test Reaches Shared Helper With Medium List
    Resolve Name    Probe    ${MEDIUM}

S2 Second Test Reaches Same Helper With Medium List
    Resolve Name    Probe    ${MEDIUM}

S3 Control Reaches Same Helper With Tiny List
    Resolve Name    Probe    ${TINY}

*** Keywords ***
Resolve Name
    [Arguments]    ${prefix}    ${items}
    FOR    ${i}    IN    @{items}
        FOR    ${j}    IN    @{items}
            FOR    ${k}    IN    @{items}
                FOR    ${m}    IN    @{items}
                    ${name}    Catenate    SEPARATOR=    ${prefix}    ${i}    ${j}    ${k}    ${m}
                    Run Keyword    ${name}
                END
            END
        END
    END

Probe${tail}
    No Operation
