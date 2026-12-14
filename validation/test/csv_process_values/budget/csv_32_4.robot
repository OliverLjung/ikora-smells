*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            ${x}    Evaluate    next(__import__("csv").reader(["sample"]))[0]
            ${x}    Evaluate    next(__import__("csv").reader(["sample"]))[0]
            ${x}    Evaluate    next(__import__("csv").reader(["sample"]))[0]
            ${x}    Evaluate    next(__import__("csv").reader(["sample"]))[0]
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
