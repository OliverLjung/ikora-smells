*** Settings ***

*** Keywords ***
Node 3
    [Arguments]    ${target}    ${label}
    Import Resource    ${CURDIR}/target.resource
