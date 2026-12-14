*** Settings ***
Library    bootstrap.py
*** Test Cases ***
Example
    Load Tool
    ${result}    Launch Action
    Should Be Equal    ${result}    ok
