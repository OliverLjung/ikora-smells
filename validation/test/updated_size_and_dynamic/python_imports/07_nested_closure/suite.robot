*** Settings ***
Library    bootstrap.py
Resource    resources/relay.resource
*** Test Cases ***
Unqualified
    Relay One    ${CURDIR}/payloads/${LIBNAME}
    ${value}    Launch Action
    Should Be Equal    ${value}    worked
Qualified
    Relay One    ${CURDIR}/payloads/${LIBNAME}
    ${value}    task.Launch Action
    Should Be Equal    ${value}    worked
*** Keywords ***
Relay One
    [Arguments]    ${path}
    Relay Two    ${path}
Relay Two
    [Arguments]    ${path}
    Load Tool    ${path}
