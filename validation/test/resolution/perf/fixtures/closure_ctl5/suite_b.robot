*** Settings ***
Library          Collections
Resource         ctx_1.resource
Resource         ctx_2.resource

*** Test Cases ***
T0002 Literal Tail C02
    Caller Context 02    run_02
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0003 Missing Import C02
    Caller Context 02    run_02
    Isolated Extra Keyword

T0005 Literal Tail C01
    Caller Context 01    run_01
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0008 Probe C00
    Caller Context 00    run_00
    Run Keyword    ${PROBE_KW}    probe

T0011 Probe C04
    Caller Context 04    run_04
    Run Keyword    ${PROBE_KW}    probe

T0014 Probe C04
    Caller Context 04    run_04
    Run Keyword    ${PROBE_KW}    probe

T0017 Probe C02
    Caller Context 02    run_02
    Run Keyword    ${PROBE_KW}    probe

T0020 Probe C00
    Caller Context 00    run_00
    Run Keyword    ${PROBE_KW}    probe

