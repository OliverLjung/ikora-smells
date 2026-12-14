*** Settings ***
Library          Collections
Variables        table.yaml

*** Test Cases ***
D1 Values From Variable File Item Access
    &{vals}    Create Dictionary    A=${CFG}[flag]    B=${CFG}[flag]
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B
    FOR    ${k}    IN    A    B
        ${v}    Get From Dictionary    ${vals}    ${k}
        ${kw}    Get From Dictionary    ${kws}    ${k}
        Run Keyword    ${kw}    ${v}
    END

D2 Get From Dictionary On Partly Known Dictionary
    &{vals}    Create Dictionary    A=${UNKNOWN}    B=y
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B
    FOR    ${k}    IN    A    B
        ${v}    Get From Dictionary    ${vals}    ${k}
        ${kw}    Get From Dictionary    ${kws}    ${k}
        Run Keyword    ${kw}    ${v}
    END

D3 Literal Values Control
    &{vals}    Create Dictionary    A=x    B=y
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B
    FOR    ${k}    IN    A    B
        ${v}    Get From Dictionary    ${vals}    ${k}
        ${kw}    Get From Dictionary    ${kws}    ${k}
        Run Keyword    ${kw}    ${v}
    END


*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
