*** Settings ***
Library          OperatingSystem
Library          String

*** Variables ***
@{LIST}    f1    f2    f3    f4    f5    f6

*** Test Cases ***
V1 Environment Name After Exhausting Loop
    Spin    ${LIST}
    ${n}    Get Environment Variable    TARGET_KEYWORD
    Run Keyword    ${n}

V2 Library Value Name After Exhausting Loop
    Spin    ${LIST}
    ${n}    Generate Random String    4
    Run Keyword    ${n}

V3 Control Literal Name After Exhausting Loop
    Spin    ${LIST}
    ${n}    Set Variable    Spin
    Run Keyword    ${n}    ${LIST}

*** Keywords ***
Spin
    [Arguments]    ${items}
    FOR    ${a}    IN    @{items}
        FOR    ${b}    IN    @{items}
            FOR    ${c}    IN    @{items}
                Log    ${a}${b}${c}
            END
        END
    END
