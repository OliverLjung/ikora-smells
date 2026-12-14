*** Settings ***
Resource    layer1.resource

*** Keywords ***
Orchestrate
    [Arguments]    ${target}
    ${i}    Set Variable    ${0}
    WHILE    ${i} < 2
        Node 0    ${target}    right
        ${i}    Evaluate    ${i} + 1
    END
Node 0
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    '${label}' == 'left'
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
        IF    '${label}' == 'left'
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
        IF    '${label}' == 'left'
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
        IF    '${label}' == 'left'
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
        IF    '${label}' == 'left'
            Node 5    ${target}    left
        ELSE
            Node 5    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 5
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    '${label}' == 'left'
            Node 6    ${target}    left
        ELSE
            Node 6    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
