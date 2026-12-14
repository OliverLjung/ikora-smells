*** Settings ***
Library          Collections
Resource         ctx_1.resource
Resource         ctx_2.resource

*** Test Cases ***
T0002 Probe C05
    Caller Context 05    run_05
    Run Keyword    ${PROBE_KW}    probe

T0005 Misspelled C00
    Caller Context 00    run_00
    Lgo    done

T0008 Literal Tail C04
    Caller Context 04    run_04
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0011 Literal Tail C02
    Caller Context 02    run_02
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0014 Misspelled C04
    Caller Context 04    run_04
    Lgo    done

T0017 Probe C05
    Caller Context 05    run_05
    Run Keyword    ${PROBE_KW}    probe

T0020 Probe C00
    Caller Context 00    run_00
    Run Keyword    ${PROBE_KW}    probe

