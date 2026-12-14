*** Settings ***
Resource    resources/helpers.resource
*** Test Cases ***
06_repeat
    ${target}    Set Variable    ${TARGET}
    Helper 0
    Repeat Keyword    1    ${target}
*** Keywords ***
Return Target
    RETURN    ${TARGET}
