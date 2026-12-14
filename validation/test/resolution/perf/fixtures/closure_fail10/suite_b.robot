*** Settings ***
Library          Collections
Resource         ctx_1.resource
Resource         ctx_2.resource

*** Test Cases ***
T0002 Probe C00
    Caller Context 00    run_00
    Run Keyword    ${PROBE_KW}    probe

T0005 Probe C05
    Caller Context 05    run_05
    Run Keyword    ${PROBE_KW}    probe

T0008 Literal Tail C01
    Caller Context 01    run_01
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0011 Literal Tail C00
    Caller Context 00    run_00
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0014 Literal Tail C01
    Caller Context 01    run_01
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0017 Probe C03
    Caller Context 03    run_03
    Run Keyword    ${PROBE_KW}    probe

T0020 Probe C00
    Caller Context 00    run_00
    Run Keyword    ${PROBE_KW}    probe

