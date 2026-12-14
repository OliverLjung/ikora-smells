*** Settings ***
Library          OperatingSystem

*** Test Cases ***
N1 Two Nested Loops Of Six Known Items
    FOR    ${a}    IN    1    2    3    4    5    6
        FOR    ${b}    IN    a    b    c    d    e    f
            Run Keyword    Visit ${a}-${b}
        END
    END

N2 Helper With Three Nested Loops Over A Known List
    @{xs}    Create List    1    2    3    4    5
    Walk    ${xs}

N3 Two Nested Loops Of Six Name From Environment Control
    ${kind}    Get Environment Variable    KIND
    FOR    ${a}    IN    1    2    3    4    5    6
        FOR    ${b}    IN    a    b    c    d    e    f
            Run Keyword    ${kind}    ${a}    ${b}
        END
    END


*** Keywords ***
Walk
    [Arguments]    ${items}
    FOR    ${a}    IN    @{items}
        FOR    ${b}    IN    @{items}
            FOR    ${c}    IN    1    2    3    4
                Run Keyword    Visit ${a}-${c}
            END
        END
    END

Visit ${first}-${second}
    No Operation
