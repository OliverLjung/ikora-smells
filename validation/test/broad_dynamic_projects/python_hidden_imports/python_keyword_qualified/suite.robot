*** Settings ***
Library    bootstrap.py
*** Test Cases ***
Example
    Load Tool
    ${result}    tool.Launch Action
    Should Be Equal    ${result}    ok
