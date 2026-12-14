*** Settings ***
Library    bootstrap.py
*** Test Cases ***
Unqualified
    Load Tool    ${CURDIR}/lib/tool.py
    ${value}    Launch Action
    Should Be Equal    ${value}    loaded
Qualified
    Load Tool    ${CURDIR}/lib/tool.py
    ${value}    tool.Launch Action
    Should Be Equal    ${value}    loaded
