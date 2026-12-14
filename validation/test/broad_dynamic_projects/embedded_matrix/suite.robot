*** Settings ***
Library    String
Resource    assets/actions.resource
*** Test Cases ***
evaluate_lambda / direct
    ${kind}    Set Variable    ${KIND}
    ${value}    Evaluate    (lambda x,y: x.lower()+y)($BASE, $SUFFIX)
    Run Keyword    Check ${kind} Something ${value}

evaluate_lambda / if
    ${kind}    Set Variable    ${KIND}
    ${value}    Evaluate    (lambda x,y: x.lower()+y)($BASE, $SUFFIX)
    IF    True
        Run Keyword    Check ${kind} Something ${value}
    END

evaluate_lambda / loop
    ${kind}    Set Variable    ${KIND}
    ${value}    Evaluate    (lambda x,y: x.lower()+y)($BASE, $SUFFIX)
    FOR    ${i}    IN RANGE    1
        Run Keyword    Check ${kind} Something ${value}
    END

evaluate_lambda / forward
    ${kind}    Set Variable    ${KIND}
    ${value}    Evaluate    (lambda x,y: x.lower()+y)($BASE, $SUFFIX)
    Forward Embedded    ${kind}    ${value}

evaluate_lambda / wrapper
    ${kind}    Set Variable    ${KIND}
    ${value}    Evaluate    (lambda x,y: x.lower()+y)($BASE, $SUFFIX)
    ${ok}    Run Keyword And Return Status    Check ${kind} Something ${value}
    Should Be True    ${ok}

call_method / direct
    ${kind}    Set Variable    ${KIND}
    ${base}    Call Method    ${BASE}    lower
    ${value}    Catenate    SEPARATOR=    ${base}    ${SUFFIX}
    Run Keyword    Check ${kind} Something ${value}

call_method / if
    ${kind}    Set Variable    ${KIND}
    ${base}    Call Method    ${BASE}    lower
    ${value}    Catenate    SEPARATOR=    ${base}    ${SUFFIX}
    IF    True
        Run Keyword    Check ${kind} Something ${value}
    END

call_method / loop
    ${kind}    Set Variable    ${KIND}
    ${base}    Call Method    ${BASE}    lower
    ${value}    Catenate    SEPARATOR=    ${base}    ${SUFFIX}
    FOR    ${i}    IN RANGE    1
        Run Keyword    Check ${kind} Something ${value}
    END

call_method / forward
    ${kind}    Set Variable    ${KIND}
    ${base}    Call Method    ${BASE}    lower
    ${value}    Catenate    SEPARATOR=    ${base}    ${SUFFIX}
    Forward Embedded    ${kind}    ${value}

call_method / wrapper
    ${kind}    Set Variable    ${KIND}
    ${base}    Call Method    ${BASE}    lower
    ${value}    Catenate    SEPARATOR=    ${base}    ${SUFFIX}
    ${ok}    Run Keyword And Return Status    Check ${kind} Something ${value}
    Should Be True    ${ok}

*** Keywords ***
Forward Embedded
    [Arguments]    ${kind}    ${value}
    Run Keyword    Check ${kind} Something ${value}
