*** Settings ***

*** Variables ***
@{BIG}      b1    b2    b3    b4    b5    b6    b7    b8    b9    b10    b11    b12    b13
...         b14    b15    b16    b17    b18    b19    b20    b21    b22    b23    b24    b25
@{SMALL}    b1    b2    b3

*** Test Cases ***
R1 Helper Reached Twice In One Test
    Resolve Name    Probe    ${BIG}
    Resolve Name    Probe    ${BIG}

R2 Helper Then Evaluated Name
    Resolve Name    Probe    ${BIG}
    ${n}    Evaluate    "Probe" + str(len($BIG))
    Run Keyword    ${n}

R3 Control Small List Only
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
