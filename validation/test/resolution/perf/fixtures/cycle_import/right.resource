*** Settings ***
Resource         left.resource

*** Keywords ***
Right Step
    [Arguments]    ${tag}
    Left Step    ${tag}
    Log    ${tag}
