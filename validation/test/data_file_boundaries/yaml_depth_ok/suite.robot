*** Settings ***
Variables    variables.yaml

*** Test Cases ***
YAML depth control
    Should Be Equal    ${TARGET}    Actual Keyword
    Run Keyword    ${TARGET}

*** Keywords ***
Actual Keyword
    No Operation
