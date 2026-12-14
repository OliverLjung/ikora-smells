*** Settings ***
Library    bootstrap.py
*** Test Cases ***
Example
    IF    True
        Load Tool
    END
    ${result}    Launch Action
    Should Be Equal    ${result}    ok
