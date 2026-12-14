*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            ${x}    Evaluate    1 + 1
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
