*** Test Cases ***
Loop Threshold
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
