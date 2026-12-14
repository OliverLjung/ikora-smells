*** Settings ***

*** Keywords ***
Node 17
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 18    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 18
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 19    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 19
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 20    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 20
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 21    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 21
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 22    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 22
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 23    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 23
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 24    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 24
    [Arguments]    ${target}
    Run Keyword    ${target}
