*** Settings ***
Library    bootstrap.py
Resource    config/relay.resource
*** Test Cases ***
Unqualified
    Load Tool    ${LIBNAME}
    ${value}    Launch Action
    Should Be Equal    ${value}    loaded
Qualified
    Load Tool    ${LIBNAME}
    ${value}    tool.Launch Action
    Should Be Equal    ${value}    loaded
