*** Settings ***
Library          Collections
Variables        table.yaml

*** Test Cases ***
U1 Mutated By A Keyword Before The Loop
    Enable Flag
    &{vals}    Create Dictionary    A=${CFG}[flag]    B=${CFG}[flag]
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B
    FOR    ${k}    IN    A    B
        ${v}    Get From Dictionary    ${vals}    ${k}
        ${kw}    Get From Dictionary    ${kws}    ${k}
        Run Keyword    ${kw}    ${v}
    END

U2 Serialised By Evaluate Before The Loop
    ${text}    Evaluate    json.dumps($CFG)    modules=json
    &{vals}    Create Dictionary    A=${CFG}[flag]    B=${CFG}[flag]
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B
    FOR    ${k}    IN    A    B
        ${v}    Get From Dictionary    ${vals}    ${k}
        ${kw}    Get From Dictionary    ${kws}    ${k}
        Run Keyword    ${kw}    ${v}
    END

U3 Local Dictionary Control
    &{cfg}    Create Dictionary    flag=true
    &{vals}    Create Dictionary    A=${cfg}[flag]    B=${cfg}[flag]
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B
    FOR    ${k}    IN    A    B
        ${v}    Get From Dictionary    ${vals}    ${k}
        ${kw}    Get From Dictionary    ${kws}    ${k}
        Run Keyword    ${kw}    ${v}
    END


*** Keywords ***
Enable Flag
    Set To Dictionary    ${CFG}    flag=false

Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
