*** Settings ***
Resource    resources/helpers.resource
*** Test Cases ***
01_resource_direct
    ${target}    Set Variable    ${TARGET}
    Helper 0
    Run Keyword    ${target}
*** Keywords ***
Return Target
    RETURN    ${TARGET}
