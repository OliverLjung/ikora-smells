*** Settings ***
Library          Collections
Resource         common.resource
Resource         closure_000.resource

*** Keywords ***
Caller Context 01
    [Arguments]    ${tag}
    Closure Entry 007    ${tag}
    Closure Entry 008    ${tag}
    Closure Entry 009    ${tag}
    Closure Entry 000    ${tag}
    Closure Entry 001    ${tag}
    Closure Entry 002    ${tag}
    Closure Entry 003    ${tag}
    Closure Entry 004    ${tag}
    Closure Entry 005    ${tag}
    Closure Entry 006    ${tag}
    Set Test Variable    ${PROBE_KW}    Log

Caller Context 03
    [Arguments]    ${tag}
    Closure Entry 001    ${tag}
    Closure Entry 002    ${tag}
    Closure Entry 003    ${tag}
    Closure Entry 004    ${tag}
    Closure Entry 005    ${tag}
    Closure Entry 006    ${tag}
    Closure Entry 007    ${tag}
    Closure Entry 008    ${tag}
    Closure Entry 009    ${tag}
    Closure Entry 000    ${tag}
    Set Test Variable    ${PROBE_KW}    Log

Caller Context 05
    [Arguments]    ${tag}
    Closure Entry 005    ${tag}
    Closure Entry 006    ${tag}
    Closure Entry 007    ${tag}
    Closure Entry 008    ${tag}
    Closure Entry 009    ${tag}
    Closure Entry 000    ${tag}
    Closure Entry 001    ${tag}
    Closure Entry 002    ${tag}
    Closure Entry 003    ${tag}
    Closure Entry 004    ${tag}
    Set Test Variable    ${PROBE_KW}    Log

