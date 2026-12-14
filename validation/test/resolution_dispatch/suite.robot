*** Settings ***
Library          Collections
Library          OperatingSystem

*** Variables ***
@{NAMES}    Log    Log To Console    Set Variable
@{MORE}     Log    Set Variable
&{OUT}

*** Test Cases ***
D1 Dispatch Over Literal Names
    FOR    ${i}    ${kw}    IN ENUMERATE    @{NAMES}
        IF    ${i} == 5    CONTINUE
        ${r}=    Run Keyword    ${kw}    ${i}
        Set To Dictionary    ${OUT}    ${kw}=${r}
    END

D2 Dispatch Nested Over Literal Names
    FOR    ${i}    ${a}    IN ENUMERATE    @{NAMES}
        FOR    ${b}    IN    @{MORE}
            ${r}=    Run Keyword    ${b}    ${a}
            Set To Dictionary    ${OUT}    ${i}=${r}
        END
    END

D3 Dispatch With Environment Name Control
    FOR    ${i}    ${kw}    IN ENUMERATE    @{NAMES}
        ${n}=    Get Environment Variable    TARGET_KEYWORD
        Run Keyword    ${n}    ${i}
    END
