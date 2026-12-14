*** Settings ***
Library    bootstrap.py
*** Test Cases ***
Unqualified
    Configure Tool    ${CURDIR}/lib/tool.py
    Load Tool
    ${value}    Launch Action
    Should Be Equal    ${value}    loaded
Qualified
    Configure Tool    ${CURDIR}/lib/tool.py
    Load Tool
    ${value}    tool.Launch Action
    Should Be Equal    ${value}    loaded
