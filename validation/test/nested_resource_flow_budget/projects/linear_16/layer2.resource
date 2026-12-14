*** Settings ***

*** Keywords ***
Node 12
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 13    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 13
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 14    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 14
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 15    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 15
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 16    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 16
    [Arguments]    ${target}
    Run Keyword    ${target}
