*** Settings ***
Resource    resources/helpers.resource
*** Test Cases ***
12_variable_from_keyword
    ${target}    Return Target
    Helper 0
    Run Keyword    ${target}
*** Keywords ***
Return Target
    RETURN    ${TARGET}
