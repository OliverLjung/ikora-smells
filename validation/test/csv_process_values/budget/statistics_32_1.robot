*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            ${x}    Evaluate    __import__("statistics").mean([1, 2, 3])
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
