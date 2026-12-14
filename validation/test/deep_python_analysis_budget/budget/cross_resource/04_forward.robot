*** Settings ***
Resource    resources/helpers.resource
*** Test Cases ***
04_forward
    ${target}    Set Variable    ${TARGET}
    Helper 0
    Forward    ${target}
*** Keywords ***
Return Target
    RETURN    ${TARGET}
