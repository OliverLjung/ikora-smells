*** Settings ***
Resource    layer1.resource

*** Keywords ***
Orchestrate
    [Arguments]    ${target}
    ${i}    Set Variable    ${0}
    WHILE    ${i} < 2
        Node 0    ${target}    root
        ${i}    Evaluate    ${i} + 1
    END
Node 0
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $False
            Node 1    ${target}    left
        ELSE
            Node 1    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 1
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $False
            Node 2    ${target}    left
        ELSE
            Node 2    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 2
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $False
            Node 3    ${target}    left
        ELSE
            Node 3    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 3
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $False
            Node 4    ${target}    left
        ELSE
            Node 4    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 4
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $False
            Node 5    ${target}    left
        ELSE
            Node 5    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
