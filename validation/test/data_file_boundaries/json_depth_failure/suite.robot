*** Settings ***
Variables    variables.json

*** Test Cases ***
JSON deep data
    Should Be Equal    ${TARGET}    Actual Keyword
    Run Keyword    ${TARGET}

*** Keywords ***
Actual Keyword
    No Operation
