*** Settings ***
Library    bootstrap.py
*** Test Cases ***
Example
    Load Tool Via Helper
    ${result}    Launch Action
    Should Be Equal    ${result}    ok
