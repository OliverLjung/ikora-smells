*** Keywords ***
Verify Value
    [Arguments]    ${value}
    Should Not Be Empty    ${value}
