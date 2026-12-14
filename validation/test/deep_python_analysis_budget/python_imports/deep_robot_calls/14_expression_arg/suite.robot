*** Settings ***
Library    bootstrap.py
Resource    resources/shared.resource
*** Test Cases ***
Unqualified
    ${name}    Evaluate    $LIBNAME.upper().lower()
    Load Tool    ${CURDIR}/lib/${name}
    ${value}    Launch Action
    Should Be Equal    ${value}    loaded
Qualified
    ${name}    Evaluate    $LIBNAME.upper().lower()
    Load Tool    ${CURDIR}/lib/${name}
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
