*** Settings ***

*** Test Cases ***
D1 Fan Two With Name Never Defined
    Walk    14    ${MISSING}    2

D2 Fan Two With Known Name
    Walk    14    ProbeLeaf    2

D3 Control Fan One With Name Never Defined
    Walk    14    ${MISSING}    1

*** Keywords ***
Walk
    [Arguments]    ${depth}    ${name}    ${fan}
    IF    ${depth} > 0
        Walk    ${depth - 1}    ${name}    ${fan}
        IF    ${fan} == 2
            Walk    ${depth - 1}    ${name}    ${fan}
        END
    ELSE
        Run Keyword    ${name}
    END

Probe${tail}
    No Operation
