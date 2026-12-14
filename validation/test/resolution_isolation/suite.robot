*** Settings ***
Library    Collections
Library    String

*** Variables ***
&{CMDS}    cmd-a=Target Keyword A    cmd-b=Target Keyword B

*** Test Cases ***
N1 Loop Then Log Then Call
    FOR    ${t}    IN    Target Keyword A    Target Keyword B
        Log    ${t}
        Run Keyword    ${t}
    END

N2 Loop Var Into Nested Loop
    FOR    ${t}    IN    Target Keyword A    Target Keyword B
        FOR    ${v}    IN    1    2
            Run Keyword    ${t}    ${v}
        END
    END

N3 Loop Var Into If
    FOR    ${t}    IN    Target Keyword A    Target Keyword B
        IF    ${True}
            Run Keyword    ${t}
        END
    END

N4 Set Variable Then Nested Loop No Outer Loop
    ${kw}    Set Variable    Target Keyword A
    FOR    ${v}    IN    1    2
        Run Keyword    ${kw}    ${v}
    END

N5 Evaluate Dollar Syntax In Loop
    FOR    ${t}    IN    Target Keyword A    Target Keyword B
        ${flag}    Evaluate    $t != 'N'
        Run Keyword    ${t}    ${flag}
    END

N6 Unsupported Evaluate Unrelated
    ${kw}    Set Variable    Target Keyword A
    ${flag}    Evaluate    'x' not in ['N']
    Run Keyword    ${kw}    ${flag}

N7 Unsupported Evaluate In Loop Unrelated
    FOR    ${t}    IN    Target Keyword A    Target Keyword B
        ${flag}    Evaluate    'x' not in ['N']
        Run Keyword    ${t}    ${flag}
    END

N8 Unknown If No Assignment
    ${kw}    Set Variable    Target Keyword A
    IF    $UNKNOWN_FLAG
        Log    x
    END
    Run Keyword    ${kw}

N9 Unknown If Call Inside
    ${kw}    Set Variable    Target Keyword A
    IF    $UNKNOWN_FLAG
        Run Keyword    ${kw}
    END

N10 Unknown If Fail Inside
    ${kw}    Set Variable    Target Keyword A
    IF    $UNKNOWN_FLAG
        Fail    stop
    END
    Run Keyword    ${kw}

N11 Replace String Token Absent Literal
    ${c}    Set Variable    cmd-a
    ${c}    Replace String    ${c}    TOKEN    x
    Run Keyword    ${CMDS}[${c}]

N12 Replace String Token Absent Unknown Replacement
    ${c}    Set Variable    cmd-a
    ${c}    Replace String    ${c}    TOKEN    ${UNKNOWN}
    Run Keyword    ${CMDS}[${c}]

*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
