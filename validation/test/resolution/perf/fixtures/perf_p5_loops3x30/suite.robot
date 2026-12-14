*** Settings ***

*** Test Cases ***
P5 Three Nested Loops Over Thirty Items Call A Helper
    @{xs}    Create List    1    2    3    4    5    6    7    8    9    10    11    12    13    14    15
    ...    16    17    18    19    20    21    22    23    24    25    26    27    28    29    30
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
