*** Settings ***
Resource    layer2.resource

*** Keywords ***
Node 5
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 6    ${target}    right
        ELSE
            Node 6    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
Node 6
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 7    ${target}    right
        ELSE
            Node 7    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
Node 7
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 8    ${target}    right
        ELSE
            Node 8    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
Node 8
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 9    ${target}    right
        ELSE
            Node 9    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
