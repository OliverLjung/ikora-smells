*** Settings ***
Library          Collections

*** Test Cases ***
I1 Inner Loop Mixed Item List
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B
    FOR    ${k}    IN    A    B
        ${kw}    Get From Dictionary    ${kws}    ${k}
        FOR    ${v}    IN    ${UNKNOWN}    N    ${EMPTY}
            Run Keyword    ${kw}    ${v}
        END
    END

I2 Evaluate Over The Unknown Inner Item
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B
    FOR    ${k}    IN    A    B
        ${kw}    Get From Dictionary    ${kws}    ${k}
        FOR    ${v}    IN    ${UNKNOWN}    N
            ${e}    Evaluate    '${v}' not in ['N']
            Run Keyword    ${kw}    ${v}    ${e}
        END
    END

I3 Known Inner Items Control
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B
    FOR    ${k}    IN    A    B
        ${kw}    Get From Dictionary    ${kws}    ${k}
        FOR    ${v}    IN    Y    N    ${EMPTY}
            ${e}    Evaluate    '${v}' not in ['N']
            Run Keyword    ${kw}    ${v}    ${e}
        END
    END


*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
