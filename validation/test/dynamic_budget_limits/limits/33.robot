*** Test Cases ***
Loop Threshold
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    33
        FOR    ${b}    IN RANGE    33
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
