*** Settings ***
Resource    layer2.resource

*** Keywords ***
Node 4
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 5    ${target}    right
        ELSE
            Node 5    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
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
