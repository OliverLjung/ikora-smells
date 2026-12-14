*** Settings ***
Library    bootstrap.py
Resource    resources/shared.resource
*** Test Cases ***
Unqualified
    IF    True
        Load Tool    ${CURDIR}/lib/${LIBNAME}
    END
    ${value}    Launch Action
    Should Be Equal    ${value}    loaded
Qualified
    IF    True
        Load Tool    ${CURDIR}/lib/${LIBNAME}
    END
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
