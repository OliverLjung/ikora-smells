*** Settings ***
Library          Collections
Resource         ctx_1.resource
Resource         ctx_2.resource

*** Test Cases ***
T0003 Probe C04
    Caller Context 04    run_04
    Run Keyword    ${PROBE_KW}    probe

T0004 Missing Import C01
    Caller Context 01    run_01
    Isolated Extra Keyword

T0006 Literal Tail C00
    Caller Context 00    run_00
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0009 Probe C02
    Caller Context 02    run_02
    Run Keyword    ${PROBE_KW}    probe

T0012 Probe C01
    Caller Context 01    run_01
    Run Keyword    ${PROBE_KW}    probe

T0015 Probe C00
    Caller Context 00    run_00
    Run Keyword    ${PROBE_KW}    probe

T0018 Missing Import C03
    Caller Context 03    run_03
    Isolated Extra Keyword

