*** Settings ***
Library    bootstrap.py
Resource    config/relay.resource
*** Test Cases ***
Unqualified
    Load Tool    ${CURDIR}/lib    ${CONFIG}[library][file]
    ${value}    Launch Action
    Should Be Equal    ${value}    loaded
Qualified
    Load Tool    ${CURDIR}/lib    ${CONFIG}[library][file]
    ${value}    tool.Launch Action
    Should Be Equal    ${value}    loaded
