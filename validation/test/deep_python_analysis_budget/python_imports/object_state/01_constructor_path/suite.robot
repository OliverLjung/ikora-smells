*** Settings ***
Library    bootstrap.py    ${CURDIR}/lib/tool.py
*** Test Cases ***
Unqualified
    Load Tool
    ${value}    Launch Action
    Should Be Equal    ${value}    loaded
Qualified
    Load Tool
    ${value}    tool.Launch Action
    Should Be Equal    ${value}    loaded
