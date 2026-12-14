*** Settings ***
Library    bootstrap.py
*** Test Cases ***
Example
    Run Keyword    Load Tool
    ${result}    Launch Action
    Should Be Equal    ${result}    ok
