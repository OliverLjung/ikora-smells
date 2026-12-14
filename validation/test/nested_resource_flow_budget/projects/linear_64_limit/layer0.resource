*** Settings ***
Resource    layer1.resource

*** Keywords ***
Node 0
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 1    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 1
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 2    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 2
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 3    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 3
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 4    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 4
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 5    ${target}
        ${n}    Evaluate    $n + 1
    END
Node 5
    [Arguments]    ${target}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 6    ${target}
        ${n}    Evaluate    $n + 1
    END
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
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        Node 17    ${target}
        ${n}    Evaluate    $n + 1
    END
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
