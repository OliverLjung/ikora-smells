*** Settings ***
Library    Collections

*** Variables ***
@{EMPTY_STEPS}
@{STEPS_A}    Target Keyword A
@{STEPS_B}    Target Keyword B

*** Test Cases ***
A1 If Else Unknown Condition Assign
    IF    ${UNKNOWN_FLAG}
        ${kw}    Set Variable    Target Keyword A
    ELSE
        ${kw}    Set Variable    Target Keyword B
    END
    Run Keyword    ${kw}

A2 Default Then If Without Else
    ${kw}    Set Variable    Target Keyword A
    IF    ${UNKNOWN_FLAG}
        ${kw}    Set Variable    Target Keyword B
    END
    Run Keyword    ${kw}

A3 Else If Chain Unknown Conditions
    IF    '${UNKNOWN}' == 'a'
        ${kw}    Set Variable    Target Keyword A
    ELSE IF    '${UNKNOWN}' == 'b'
        ${kw}    Set Variable    Target Keyword B
    ELSE
        ${kw}    Set Variable    Target Keyword A
    END
    Run Keyword    ${kw}

A4 Branch Selects List Then Loop
    ${steps}    Create List
    IF    '${UNKNOWN}' == 'a'
        ${steps}    Set Variable    ${STEPS_A}
    ELSE
        ${steps}    Set Variable    ${STEPS_B}
    END
    FOR    ${s}    IN    @{steps}
        Run Keyword    ${s}
    END

A5 Branch Flag Then Conditional Continue
    FOR    ${t}    IN    Target Keyword A    Target Keyword B
        ${applied}    Set Variable    ${False}
        IF    '${UNKNOWN}' == 'a'
            ${applied}    Set Variable    ${True}
        END
        IF    not ${applied}
            CONTINUE
        END
        Run Keyword    ${t}
    END

A6 Unknown And False Is False
    ${steps}    Create List
    IF    '${UNKNOWN}' == 'a' and ${EMPTY_STEPS} != @{EMPTY}
        ${steps}    Set Variable    ${EMPTY_STEPS}
    ELSE IF    ${STEPS_A} != @{EMPTY}
        ${steps}    Set Variable    ${STEPS_A}
    END
    FOR    ${s}    IN    @{steps}
        Run Keyword    ${s}
    END

A7 Unknown Or True Is True
    IF    '${UNKNOWN}' == 'a' or ${True}
        ${kw}    Set Variable    Target Keyword A
    ELSE
        ${kw}    Set Variable    ${UNKNOWN}
    END
    Run Keyword    ${kw}

A9 Unknown Continue Then Loop Var Call
    FOR    ${t}    IN    Target Keyword A    Target Keyword B
        IF    '${UNKNOWN}' == 'a'
            CONTINUE
        END
        Run Keyword    ${t}
    END

A10 Unknown Break Then Loop Var Call
    FOR    ${t}    IN    Target Keyword A    Target Keyword B
        Run Keyword    ${t}
        IF    '${UNKNOWN}' == 'a'
            BREAK
        END
    END

A12 Dollar Unknown If Else Assign
    IF    $UNKNOWN_FLAG
        ${kw}    Set Variable    Target Keyword A
    ELSE
        ${kw}    Set Variable    Target Keyword B
    END
    Run Keyword    ${kw}

A13 Inline Unknown Condition Log Only
    ${kw}    Set Variable    Target Keyword A
    IF    '${UNKNOWN}' == 'a'
        Log    x
    END
    Run Keyword    ${kw}

A14 Dollar Unknown Continue
    FOR    ${t}    IN    Target Keyword A    Target Keyword B
        IF    $UNKNOWN_FLAG
            CONTINUE
        END
        Run Keyword    ${t}
    END

A15 Dollar Unknown Break After Call
    FOR    ${t}    IN    Target Keyword A    Target Keyword B
        Run Keyword    ${t}
        IF    $UNKNOWN_FLAG
            BREAK
        END
    END

A16 Inline Defined Unknown Value Log Only
    ${kw}    Set Variable    Target Keyword A
    ${d}    Evaluate    datetime.date.today().isoformat()    modules=datetime
    IF    '${d}' == 'a'
        Log    x
    END
    Run Keyword    ${kw}

A11 Known Branch Assign Guard
    ${mode}    Set Variable    a
    IF    '${mode}' == 'a'
        ${kw}    Set Variable    Target Keyword A
    ELSE
        ${kw}    Set Variable    ${UNKNOWN}
    END
    Run Keyword    ${kw}

*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
