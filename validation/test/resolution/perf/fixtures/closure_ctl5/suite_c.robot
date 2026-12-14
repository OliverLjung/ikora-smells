*** Settings ***
Library          Collections
Resource         ctx_1.resource
Resource         ctx_2.resource

*** Test Cases ***
T0006 Misspelled C00
    Caller Context 00    run_00
    Lgo    done

T0009 Literal Tail C03
    Caller Context 03    run_03
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0012 Literal Tail C04
    Caller Context 04    run_04
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0015 Literal Tail C05
    Caller Context 05    run_05
    Log    done
    Should Be Equal    a    a
    ${pair}=    Create List    a    b

T0016 Missing Import C05
    Caller Context 05    run_05
    Isolated Extra Keyword

T0018 Probe C05
    Caller Context 05    run_05
    Run Keyword    ${PROBE_KW}    probe

