*** Settings ***
Resource    layer2.resource

*** Keywords ***
Node 6
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    '${label}' == 'left'
            Node 7    ${target}    left
        ELSE
            Node 7    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 7
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    '${label}' == 'left'
            Node 8    ${target}    left
        ELSE
            Node 8    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 8
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    '${label}' == 'left'
            Node 9    ${target}    left
        ELSE
            Node 9    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 9
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    '${label}' == 'left'
            Node 10    ${target}    left
        ELSE
            Node 10    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 10
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    '${label}' == 'left'
            Node 11    ${target}    left
        ELSE
            Node 11    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 11
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    '${label}' == 'left'
            Node 12    ${target}    left
        ELSE
            Node 12    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
