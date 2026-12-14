*** Test Cases ***
Retry In Test Setup
    [Setup]    Set Retry Target
    Run Keyword    ${chosen}
Retry In Teardown
    [Teardown]    Dispatch Retry Target
    No Operation
Retry In Test Template
    [Template]    Dispatch Retried
    Actual Keyword
Retry Under If
    IF    $True
        ${target}    Wait Until Keyword Succeeds    1x    0s    Set Variable    Actual Keyword
        Run Keyword    ${target}
    END
Retry In Loop
    FOR    ${item}    IN    Actual Keyword
        ${target}    Wait Until Keyword Succeeds    1x    0s    Set Variable    ${item}
        Run Keyword    ${target}
    END
Retry In Try
    TRY
        ${target}    Wait Until Keyword Succeeds    1x    0s    Set Variable    Actual Keyword
        Run Keyword    ${target}
    FINALLY
        No Operation
    END
Retry In Group
    GROUP    dispatch
        ${target}    Wait Until Keyword Succeeds    1x    0s    Set Variable    Actual Keyword
        Run Keyword    ${target}
    END
*** Keywords ***
Actual Keyword
    No Operation
Set Retry Target
    ${target}    Wait Until Keyword Succeeds    1x    0s    Set Variable    Actual Keyword
    VAR    ${chosen}    ${target}    scope=TEST
Dispatch Retry Target
    ${target}    Wait Until Keyword Succeeds    1x    0s    Set Variable    Actual Keyword
    Run Keyword    ${target}
Dispatch Retried
    [Arguments]    ${expected}
    ${target}    Wait Until Keyword Succeeds    1x    0s    Set Variable    ${expected}
    Run Keyword    ${target}
