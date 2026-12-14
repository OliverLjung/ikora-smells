*** Test Cases ***
Budget embedded
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
            Execute ${target} safely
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
