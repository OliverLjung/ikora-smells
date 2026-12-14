*** Settings ***
Variables    variables.yaml

*** Test Cases ***
YAML deep data
    Should Be Equal    ${TARGET}    Actual Keyword
    Run Keyword    ${TARGET}

*** Keywords ***
Actual Keyword
    No Operation
