*** Settings ***
Resource    resources/helpers.resource
*** Test Cases ***
09_if
    ${target}    Set Variable    ${TARGET}
    Helper 0
    IF    True
        Run Keyword    ${target}
    END
*** Keywords ***
Return Target
    RETURN    ${TARGET}
