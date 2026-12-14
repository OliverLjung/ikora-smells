*** Settings ***
Variables    variables.yaml

*** Test Cases ***
YAML aliases control
    Should Be Equal    ${TARGET}    Actual Keyword
    Length Should Be    ${COPIES}    50
    Run Keyword    ${TARGET}

*** Keywords ***
Actual Keyword
    No Operation
