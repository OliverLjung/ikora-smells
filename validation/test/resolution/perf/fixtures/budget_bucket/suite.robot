*** Settings ***

*** Variables ***
@{ROWS}    g1    g2    g3    g4    g5    g6    g7    g8
@{PAIR}    g1    g2

*** Test Cases ***
B1 Exhausted Call Goes To Budget Bucket
    Sweep    ${ROWS}

B2 Twin Exhausted Call Goes To Budget Bucket
    Sweep    ${ROWS}

B3 Control Has No Exhausted Call
    Sweep    ${PAIR}

*** Keywords ***
Sweep
    [Arguments]    ${items}
    FOR    ${a}    IN    @{items}
        FOR    ${b}    IN    @{items}
            FOR    ${c}    IN    @{items}
                Run Keyword    Mark ${a} ${b} ${c}
            END
        END
    END

Mark ${x} ${y} ${z}
    No Operation
