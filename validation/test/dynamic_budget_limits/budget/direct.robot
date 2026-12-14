*** Test Cases ***
Budget direct
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
Forward
    [Arguments]    ${name}
    Run Keyword    ${name}
Execute ${name} safely
    Run Keyword    ${name}
