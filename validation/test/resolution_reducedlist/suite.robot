*** Settings ***
Library          Collections

*** Test Cases ***
R1 List Reduced In Unknown String Condition
    @{list}    Create List    A    B    C
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B    C=Target Keyword A
    IF    '${UNKNOWN}' != 'x'
        Remove Values From List    ${list}    B
    END
    FOR    ${k}    IN    @{list}
        ${kw}    Get From Dictionary    ${kws}    ${k}
        Run Keyword    ${kw}
    END

R2 List Reduced In Unknown Dollar Condition
    @{list}    Create List    A    B    C
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B    C=Target Keyword A
    IF    $UNKNOWN_FLAG
        Remove Values From List    ${list}    B    C
    END
    FOR    ${k}    IN    @{list}
        ${kw}    Get From Dictionary    ${kws}    ${k}
        Run Keyword    ${kw}
    END

R3 List Reduced Without IF Control
    @{list}    Create List    A    B    C
    &{kws}    Create Dictionary    A=Target Keyword A    B=Target Keyword B    C=Target Keyword A
    Remove Values From List    ${list}    B
    FOR    ${k}    IN    @{list}
        ${kw}    Get From Dictionary    ${kws}    ${k}
        Run Keyword    ${kw}
    END


*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
