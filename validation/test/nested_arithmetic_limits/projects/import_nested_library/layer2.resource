*** Settings ***

*** Keywords ***
Node 3
    [Arguments]    ${target}    ${label}
    Import Library    ${CURDIR}/Tool.py    AS    Runtime Tool
