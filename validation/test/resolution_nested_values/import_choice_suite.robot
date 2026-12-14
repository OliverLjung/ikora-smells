*** Settings ***
Resource         helpers.resource
Suite Setup      Import One Of Two Tables

*** Test Cases ***
N02b Names From One Of Two Variable Files Chosen At Run Time
    ${count}    Get Length    ${NAMES_TABLE}
    Run Keyword    ${NAMES_TABLE}[0]
