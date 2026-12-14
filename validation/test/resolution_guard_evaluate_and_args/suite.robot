*** Settings ***
Library    String

*** Test Cases ***
Evaluate Variable Reference
    ${base}    Set Variable    Target Keyword
    ${kw}    Evaluate    $base + ' A'
    Run Keyword    ${kw}

Evaluate Constant Ternary
    ${kw}    Evaluate    'Target Keyword A' if True else 'Target Keyword B'
    Run Keyword    ${kw}

Replace String Literal
    ${kw}    Set Variable    Target Keyword X
    ${kw}    Replace String    ${kw}    X    A
    Run Keyword    ${kw}

Loop Calls Wrapper
    FOR    ${k}    IN    Target Keyword A    Target Keyword B
        Run Wrapper    ${k}
    END

Varargs Loop
    Run All    Target Keyword A    Target Keyword B

Recursion Changed Argument
    Recurse    2    Target Keyword A

*** Keywords ***
Run Wrapper
    [Arguments]    ${name}
    Run Keyword    ${name}

Run All
    [Arguments]    @{names}
    FOR    ${n}    IN    @{names}
        Run Keyword    ${n}
    END

Recurse
    [Arguments]    ${n}    ${name}
    Run Keyword    ${name}
    IF    ${n} > 0
        ${m}    Evaluate    ${n} - 1
        Recurse    ${m}    ${name}
    END

Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
