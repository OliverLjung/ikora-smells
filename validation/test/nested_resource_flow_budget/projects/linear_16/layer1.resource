*** Settings ***
Resource    layer2.resource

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
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 9    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 9
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 10    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 10
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 11    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 11
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 12    ${target}
        ${n}    Evaluate    $n + 1
    END
