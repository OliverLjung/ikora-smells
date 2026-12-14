*** Settings ***
Library          Collections
Library          OperatingSystem

*** Test Cases ***
B1 Four Nested Loops Known Data
    @{xs}    Create List    1    2    3
    ${kind}    Set Variable    Foo
    FOR    ${a}    IN    @{xs}
        FOR    ${b}    IN    @{xs}
            FOR    ${c}    IN    @{xs}
                FOR    ${d}    IN    @{xs}
                    Run Keyword    Probe ${kind} Level ${d.replace('x', '')}
                END
            END
        END
    END

B2 Five Nested Loops Known Data
    @{xs}    Create List    1    2    3
    ${kind}    Set Variable    Foo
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

B3 Four Nested Loops Unknown Type Control
    @{xs}    Create List    1    2    3
    ${kind}    Get Environment Variable    KIND
    FOR    ${a}    IN    @{xs}
        FOR    ${b}    IN    @{xs}
            FOR    ${c}    IN    @{xs}
                FOR    ${d}    IN    @{xs}
                    Run Keyword    Probe ${kind} Level ${d.replace('x', '')}
                END
            END
        END
    END


*** Keywords ***
Probe ${kind} Level ${name}
    No Operation
