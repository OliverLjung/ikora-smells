*** Settings ***
Resource    resources/helpers.resource
*** Test Cases ***
03_json_list
    ${target}    Set Variable    ${DATA}[targets][0]
    Helper 0
    Run Keyword    ${target}
*** Keywords ***
Return Target
    RETURN    ${TARGET}
