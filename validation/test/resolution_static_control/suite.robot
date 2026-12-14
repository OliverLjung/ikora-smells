*** Settings ***
Library          Collections

*** Test Cases ***
P1 Misspelled Keyword After Budget Loop
    Spin Through Items
    Cleanup Stagging Area

P2 Missing Library Import After Budget Loop
    Spin Through Items
    ${v}    Get Environment Variable    HOME

P3 Correct Names After Budget Loop Control
    Spin Through Items
    Cleanup Staging Area

*** Keywords ***
Spin Through Items
    @{xs}    Create List    1    2    3
    FOR    ${a}    IN    @{xs}
        FOR    ${b}    IN    @{xs}
            FOR    ${c}    IN    @{xs}
                FOR    ${d}    IN    @{xs}
                    FOR    ${e}    IN    @{xs}
                        Run Keyword    Probe Foo Level ${e.replace('x', '')}
                    END
                END
            END
        END
    END

Probe Foo Level ${name}
    No Operation

Cleanup Staging Area
    No Operation
