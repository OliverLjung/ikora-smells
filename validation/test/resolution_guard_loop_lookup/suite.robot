*** Settings ***
Library    Collections

*** Test Cases ***
L1 Item Access
    &{map}    Create Dictionary    a=Target Keyword A    b=Target Keyword B
    Run Keyword    ${map}[a]

L2 Loop Binds Value
    FOR    ${k}    IN    Target Keyword A    Target Keyword B
        Run Keyword    ${k}
    END

L3 Lookup With Loop Key
    &{map}    Create Dictionary    a=Target Keyword A    b=Target Keyword B
    FOR    ${key}    IN    a    b
        ${kw}    Get From Dictionary    ${map}    ${key}
        Run Keyword    ${kw}
    END

L4 Item Access With Loop Key
    &{map}    Create Dictionary    a=Target Keyword A    b=Target Keyword B
    FOR    ${key}    IN    a    b
        Run Keyword    ${map}[${key}]
    END

*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
