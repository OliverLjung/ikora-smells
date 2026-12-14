*** Settings ***
Resource    resources/helpers.resource
*** Test Cases ***
10_try
    ${target}    Set Variable    ${TARGET}
    Helper 0
    TRY
        Run Keyword    ${target}
    FINALLY
        No Operation
    END
*** Keywords ***
Return Target
    RETURN    ${TARGET}
