*** Settings ***
Library    bootstrap.py
Resource    resources/shared.resource
*** Test Cases ***
Unqualified
    Load Tool    ${CURDIR}/lib/${CONFIG}[library][file]
    ${value}    Launch Action
    Should Be Equal    ${value}    loaded
Qualified
    Load Tool    ${CURDIR}/lib/${CONFIG}[library][file]
    ${value}    tool.Launch Action
    Should Be Equal    ${value}    loaded
*** Keywords ***
Relay Tool
    [Arguments]    ${path}
    Load Tool    ${path}
Layer One
    [Arguments]    ${path}
    Layer Two    ${path}
Layer Two
    [Arguments]    ${path}
    Layer Three    ${path}
Layer Three
    [Arguments]    ${path}
    Load Tool    ${path}
