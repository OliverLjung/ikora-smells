*** Settings ***
Library    bootstrap.py
Resource    resources/shared.resource
*** Test Cases ***
Unqualified
    Run Keywords    No Operation    AND    Load Tool    ${CURDIR}/lib/${LIBNAME}
    ${value}    Launch Action
    Should Be Equal    ${value}    loaded
Qualified
    Run Keywords    No Operation    AND    Load Tool    ${CURDIR}/lib/${LIBNAME}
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
