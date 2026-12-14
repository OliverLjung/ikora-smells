*** Settings ***

*** Variables ***
@{BIG}      c1    c2    c3    c4    c5    c6    c7    c8    c9    c10
@{SMALL}    c1    c2

*** Test Cases ***
H1 First Test Reaches Heavy Nested Helper
    Heavy Walk    Probe    ${BIG}

H2 Second Test Reaches Heavy Nested Helper
    Heavy Walk    Probe    ${BIG}

H3 Control Reaches Heavy Nested Helper With Two Items
    Heavy Walk    Probe    ${SMALL}

*** Keywords ***
Heavy Walk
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
