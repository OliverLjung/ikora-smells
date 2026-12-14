*** Settings ***
Resource    resources/helpers.resource
*** Test Cases ***
02_resource_qualified
    ${target}    Set Variable    leaf.Target Action
    Helper 0
    Run Keyword    ${target}
*** Keywords ***
Return Target
    RETURN    ${TARGET}
