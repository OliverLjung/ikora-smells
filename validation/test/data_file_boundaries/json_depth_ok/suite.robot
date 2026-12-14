*** Settings ***
Variables    variables.json

*** Test Cases ***
JSON depth control
    Should Be Equal    ${TARGET}    Actual Keyword
    Run Keyword    ${TARGET}

*** Keywords ***
Actual Keyword
    No Operation
