*** Settings ***
Library    bootstrap.py
*** Test Cases ***
Example
    [Setup]    Load Tool
    ${result}    Launch Action
    Should Be Equal    ${result}    ok
