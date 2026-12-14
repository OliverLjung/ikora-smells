*** Settings ***
Resource    resources/helpers.resource
*** Test Cases ***
08_status
    ${target}    Set Variable    ${TARGET}
    Helper 0
    ${ok}    Run Keyword And Return Status    ${target}
    Should Be True    ${ok}
*** Keywords ***
Return Target
    RETURN    ${TARGET}
