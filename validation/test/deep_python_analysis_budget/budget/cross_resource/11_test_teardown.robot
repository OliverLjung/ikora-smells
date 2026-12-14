*** Settings ***
Resource    resources/helpers.resource
*** Test Cases ***
11_test_teardown
    [Teardown]    Run Keyword    ${target}
    Set Test Variable    ${target}    ${TARGET}
    Helper 0
*** Keywords ***
Return Target
    RETURN    ${TARGET}
