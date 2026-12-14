*** Settings ***
Library          Collections

*** Test Cases ***
T1 For Try For With Evaluate And Except
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B
    FOR    ${k}    IN    A    B
        ${kw}    Get From Dictionary    ${kws}    ${k}
        TRY
            FOR    ${v}    IN    ${UNKNOWN}    N
                ${e}    Evaluate    '${v}' not in ['N']
                Run Keyword    ${kw}    ${v}    ${e}
            END
        EXCEPT    AS    ${err}
            Log    done
        END
    END

T2 For Try For With Finally
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B
    FOR    ${k}    IN    A    B
        ${kw}    Get From Dictionary    ${kws}    ${k}
        TRY
            FOR    ${v}    IN    ${UNKNOWN}    N
                Run Keyword    ${kw}    ${v}
            END
        FINALLY
            Log    done
        END
    END

T3 Unknown Name Inside Try Control
    FOR    ${k}    IN    A    B
        TRY
            Run Keyword    ${UNKNOWN_KW}
        EXCEPT
            Log    failed
        END
    END


*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
