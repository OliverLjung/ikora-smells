*** Settings ***
Resource    resources/helpers.resource
*** Test Cases ***
07_wait
    ${target}    Set Variable    ${TARGET}
    Helper 0
    Wait Until Keyword Succeeds    1 sec    100 ms    ${target}
*** Keywords ***
Return Target
    RETURN    ${TARGET}
