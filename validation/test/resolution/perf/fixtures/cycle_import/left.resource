*** Settings ***
Resource         right.resource

*** Keywords ***
Left Step
    [Arguments]    ${tag}
    Log    ${tag}
    Should Be Equal    ${tag}    ${tag}
