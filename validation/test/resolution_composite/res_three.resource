*** Settings ***

*** Keywords ***
Helper Three
    [Arguments]    ${kind}    ${id}
    Set Test Variable    ${SCRATCH}    ${id}
    FOR    ${n}    IN    1    2
        Log    ${kind} ${n}
    END
