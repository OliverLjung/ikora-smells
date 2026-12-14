*** Settings ***
Library    bootstrap.py
Resource    resources/shared.resource
*** Test Cases ***
Unqualified
    ${path}    Set Variable    ${CURDIR}/lib/${LIBNAME}
    Relay Tool    ${path}
    ${value}    Launch Action
    Should Be Equal    ${value}    loaded
Qualified
    ${path}    Set Variable    ${CURDIR}/lib/${LIBNAME}
    Relay Tool    ${path}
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
