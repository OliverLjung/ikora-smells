*** Settings ***

*** Keywords ***
Node 6
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 7    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 7
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 8    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 8
    [Arguments]    ${target}
    Run Keyword    ${target}
