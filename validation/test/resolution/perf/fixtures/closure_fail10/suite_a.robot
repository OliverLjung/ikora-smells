*** Settings ***
Library          Collections
Resource         ctx_1.resource
Resource         ctx_2.resource
Resource         extra.resource

*** Test Cases ***
T0001 Probe C00
    Caller Context 00    run_00
    Run Keyword    ${PROBE_KW}    probe

T0004 Misspelled C04
    Caller Context 04    run_04
    Lgo    done

T0007 Probe C03
    Caller Context 03    run_03
    Run Keyword    ${PROBE_KW}    probe

T0010 Literal Tail C02
    Caller Context 02    run_02
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0013 Probe C02
    Caller Context 02    run_02
    Run Keyword    ${PROBE_KW}    probe

T0019 Probe C01
    Caller Context 01    run_01
    Run Keyword    ${PROBE_KW}    probe

