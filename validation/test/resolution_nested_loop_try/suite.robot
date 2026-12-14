*** Settings ***
Library    Collections
Library    String

*** Test Cases ***
A Outer Loop Only
    &{kws}    Create Dictionary    X=Target Keyword A    Y=Target Keyword B
    FOR    ${t}    IN    X    Y
        ${kw}    Get From Dictionary    ${kws}    ${t}
        Run Keyword    ${kw}    v
    END

B Nested Literal Loop
    &{kws}    Create Dictionary    X=Target Keyword A    Y=Target Keyword B
    FOR    ${t}    IN    X    Y
        ${kw}    Get From Dictionary    ${kws}    ${t}
        FOR    ${v}    IN    1    2
            Run Keyword    ${kw}    ${v}
        END
    END

C Try In Loop
    &{kws}    Create Dictionary    X=Target Keyword A    Y=Target Keyword B
    FOR    ${t}    IN    X    Y
        ${kw}    Get From Dictionary    ${kws}    ${t}
        TRY
            Run Keyword    ${kw}    v
        EXCEPT    AS    ${err}
            Fail    ${err}
        END
    END

D Try Without Loop
    ${kw}    Set Variable    Target Keyword A
    TRY
        Run Keyword    ${kw}
    EXCEPT    AS    ${err}
        Fail    ${err}
    END

E Inner Loop Unknown Item
    &{kws}    Create Dictionary    X=Target Keyword A    Y=Target Keyword B
    FOR    ${t}    IN    X    Y
        ${kw}    Get From Dictionary    ${kws}    ${t}
        FOR    ${v}    IN    ${UNKNOWN}    N    ${EMPTY}
            Run Keyword    ${kw}    ${v}
        END
    END

F Inner Loop Over Split String
    &{kws}    Create Dictionary    X=Target Keyword A    Y=Target Keyword B
    FOR    ${t}    IN    X    Y
        ${kw}    Get From Dictionary    ${kws}    ${t}
        @{values}    Split String    1,2    ,
        FOR    ${v}    IN    @{values}
            Run Keyword    ${kw}    ${v}
        END
    END

G Unknown Evaluate Before Call
    &{kws}    Create Dictionary    X=Target Keyword A    Y=Target Keyword B
    FOR    ${t}    IN    X    Y
        ${kw}    Get From Dictionary    ${kws}    ${t}
        ${flag}    Evaluate    '${t}' not in ['N']
        Run Keyword    ${kw}    ${flag}
    END

H Dict Value Unknown Unused
    &{init}    Create Dictionary    X=${UNKNOWN}    Y=${UNKNOWN}
    &{kws}    Create Dictionary    X=Target Keyword A    Y=Target Keyword B
    FOR    ${t}    IN    X    Y
        ${i}    Get From Dictionary    ${init}    ${t}
        ${kw}    Get From Dictionary    ${kws}    ${t}
        Run Keyword    ${kw}    ${i}
    END

*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
