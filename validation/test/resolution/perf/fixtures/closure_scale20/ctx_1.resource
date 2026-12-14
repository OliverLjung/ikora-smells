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
    Closure Entry 005    ${tag}
    Closure Entry 006    ${tag}
    Closure Entry 007    ${tag}
    Closure Entry 008    ${tag}
    Closure Entry 009    ${tag}
    Closure Entry 010    ${tag}
    Closure Entry 011    ${tag}
    Closure Entry 012    ${tag}
    Closure Entry 013    ${tag}
    Closure Entry 014    ${tag}
    Closure Entry 015    ${tag}
    Closure Entry 016    ${tag}
    Closure Entry 017    ${tag}
    Closure Entry 018    ${tag}
    Closure Entry 019    ${tag}
    Set Test Variable    ${PROBE_KW}    Log

Caller Context 02
    [Arguments]    ${tag}
    Closure Entry 014    ${tag}
    Closure Entry 015    ${tag}
    Closure Entry 016    ${tag}
    Closure Entry 017    ${tag}
    Closure Entry 018    ${tag}
    Closure Entry 019    ${tag}
    Closure Entry 000    ${tag}
    Closure Entry 001    ${tag}
    Closure Entry 002    ${tag}
    Closure Entry 003    ${tag}
    Closure Entry 004    ${tag}
    Closure Entry 005    ${tag}
    Closure Entry 006    ${tag}
    Closure Entry 007    ${tag}
    Closure Entry 008    ${tag}
    Closure Entry 009    ${tag}
    Closure Entry 010    ${tag}
    Closure Entry 011    ${tag}
    Closure Entry 012    ${tag}
    Closure Entry 013    ${tag}
    Set Test Variable    ${PROBE_KW}    Log

Caller Context 04
    [Arguments]    ${tag}
    Closure Entry 008    ${tag}
    Closure Entry 009    ${tag}
    Closure Entry 010    ${tag}
    Closure Entry 011    ${tag}
    Closure Entry 012    ${tag}
    Closure Entry 013    ${tag}
    Closure Entry 014    ${tag}
    Closure Entry 015    ${tag}
    Closure Entry 016    ${tag}
    Closure Entry 017    ${tag}
    Closure Entry 018    ${tag}
    Closure Entry 019    ${tag}
    Closure Entry 000    ${tag}
    Closure Entry 001    ${tag}
    Closure Entry 002    ${tag}
    Closure Entry 003    ${tag}
    Closure Entry 004    ${tag}
    Closure Entry 005    ${tag}
    Closure Entry 006    ${tag}
    Closure Entry 007    ${tag}
    Set Test Variable    ${PROBE_KW}    Log

