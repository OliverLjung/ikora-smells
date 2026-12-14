*** Settings ***
Library    Collections

*** Test Cases ***
C4 Evaluate On Unknown Item No Loop
    ${kw}    Set Variable    Target Keyword A
    ${e}    Evaluate    '${UNKNOWN}' not in ['N']
    Run Keyword    ${kw}    ${e}

C8 Evaluate Known Item Guard
    ${kw}    Set Variable    Target Keyword A
    ${v}    Set Variable    Y
    ${e}    Evaluate    '${v}' not in ['N']
    Run Keyword    ${kw}    ${e}

C9 Evaluate Unknown Dollar Syntax
    ${kw}    Set Variable    Target Keyword A
    ${e}    Evaluate    $UNKNOWN not in ['N']
    Run Keyword    ${kw}    ${e}

C10 Evaluate Defined Unknown Value
    ${kw}    Set Variable    Target Keyword A
    ${d}    Evaluate    datetime.date.today().isoformat()    modules=datetime
    ${e}    Evaluate    '${d}' != 'x'
    Run Keyword    ${kw}    ${e}

*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation
