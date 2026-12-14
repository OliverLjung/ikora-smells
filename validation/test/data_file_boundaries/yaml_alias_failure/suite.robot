*** Settings ***
Variables    variables.yaml

*** Test Cases ***
YAML aliases limit
    Should Be Equal    ${TARGET}    Actual Keyword
    Length Should Be    ${COPIES}    51
    Run Keyword    ${TARGET}

*** Keywords ***
Actual Keyword
    No Operation
