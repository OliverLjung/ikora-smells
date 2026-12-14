*** Settings ***

*** Variables ***
@{LONG}     e1    e2    e3    e4    e5    e6    e7    e8    e9    e10
@{SHORT}    e1    e2

*** Test Cases ***
C1 First Test Reaches Expensive Helper
    Expand Names    ${LONG}

C2 Second Test Reaches Same Expensive Helper
    Expand Names    ${LONG}

C3 Control Reaches Same Helper With Two Items
    Expand Names    ${SHORT}

*** Keywords ***
Expand Names
    [Arguments]    ${items}
    FOR    ${a}    IN    @{items}
        FOR    ${b}    IN    @{items}
            FOR    ${c}    IN    @{items}
                Run Keyword    Step ${a} ${b} ${c}
            END
        END
    END

Step ${x} ${y} ${z}
    No Operation
