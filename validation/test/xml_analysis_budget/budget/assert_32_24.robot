*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Should Be Equal    ${target}    Actual Keyword
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
