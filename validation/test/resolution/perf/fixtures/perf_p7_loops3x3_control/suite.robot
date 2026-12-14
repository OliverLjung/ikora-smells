*** Settings ***

*** Test Cases ***
P7 Three Nested Loops Over Three Items Call A Helper
    @{xs}    Create List    1    2    3
    FOR    ${a}    IN    @{xs}
        FOR    ${b}    IN    @{xs}
            FOR    ${c}    IN    @{xs}
                Step With Name    Probe${c}
            END
        END
    END

*** Keywords ***
Step With Name
    [Arguments]    ${acc}
    Run Keyword    ${acc}

Probe${tail}
    No Operation
