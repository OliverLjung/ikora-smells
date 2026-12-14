*** Settings ***
Resource         leaf.resource

*** Keywords ***
Base Step
    [Arguments]    ${tag}
    Leaf Step    ${tag}
    Log    ${tag}
