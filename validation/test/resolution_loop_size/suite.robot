*** Settings ***
Library          Collections

*** Test Cases ***
L1 Three Outer Items Inner Item Assigned In The Loop
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B    C=Target Keyword A
    ${first}    Set Variable    N
    FOR    ${k}    IN    A    B    C
        ${kw}    Get From Dictionary    ${kws}    ${k}
        TRY
            FOR    ${v}    IN    ${first}    Y
                Run Keyword    ${kw}    ${v}
            END
        EXCEPT
            Log    failed
        END
        ${first}    Set Variable    ${v}
    END

L2 Three Outer Items Literal Inner List
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B    C=Target Keyword A
    FOR    ${k}    IN    A    B    C
        ${kw}    Get From Dictionary    ${kws}    ${k}
        TRY
            FOR    ${v}    IN    N    Y
                Run Keyword    ${kw}    ${v}
            END
        EXCEPT
            Log    failed
        END
    END

L3 Two Outer Items Size Control
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B
    ${first}    Set Variable    N
    FOR    ${k}    IN    A    B
        ${kw}    Get From Dictionary    ${kws}    ${k}
        TRY
            FOR    ${v}    IN    ${first}    Y
                Run Keyword    ${kw}    ${v}
            END
        EXCEPT
            Log    failed
        END
        ${first}    Set Variable    ${v}
    END


*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
