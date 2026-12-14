*** Settings ***
Library          Collections
Resource         ctx_1.resource
Resource         ctx_2.resource

*** Test Cases ***
T0003 Literal Tail C04
    Caller Context 04    run_04
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0006 Missing Import C02
    Caller Context 02    run_02
    Isolated Extra Keyword

T0009 Probe C03
    Caller Context 03    run_03
    Run Keyword    ${PROBE_KW}    probe

T0012 Misspelled C01
    Caller Context 01    run_01
    Lgo    done

T0015 Literal Tail C05
    Caller Context 05    run_05
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0016 Missing Import C04
    Caller Context 04    run_04
    Isolated Extra Keyword

T0018 Probe C00
    Caller Context 00    run_00
    Run Keyword    ${PROBE_KW}    probe

