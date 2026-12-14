*** Settings ***
Resource    resources/helpers.resource
*** Test Cases ***
05_run_keyword_if
    ${target}    Set Variable    ${TARGET}
    Helper 0
    Run Keyword If    True    ${target}
*** Keywords ***
Return Target
    RETURN    ${TARGET}
