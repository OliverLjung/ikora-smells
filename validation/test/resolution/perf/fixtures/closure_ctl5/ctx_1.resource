*** Settings ***
Library          Collections
Resource         common.resource
Resource         closure_000.resource

*** Keywords ***
Caller Context 00
    [Arguments]    ${tag}
    Closure Entry 000    ${tag}
    Closure Entry 001    ${tag}
    Closure Entry 002    ${tag}
    Closure Entry 003    ${tag}
    Closure Entry 004    ${tag}
    Set Test Variable    ${PROBE_KW}    Log

Caller Context 02
    [Arguments]    ${tag}
    Closure Entry 004    ${tag}
    Closure Entry 000    ${tag}
    Closure Entry 001    ${tag}
    Closure Entry 002    ${tag}
    Closure Entry 003    ${tag}
    Set Test Variable    ${PROBE_KW}    Log

Caller Context 04
    [Arguments]    ${tag}
    Closure Entry 003    ${tag}
    Closure Entry 004    ${tag}
    Closure Entry 000    ${tag}
    Closure Entry 001    ${tag}
    Closure Entry 002    ${tag}
    Set Test Variable    ${PROBE_KW}    Log

