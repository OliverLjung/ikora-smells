*** Settings ***
Resource    layer2.resource

*** Keywords ***
Node 3
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 4    ${target}    right
        ELSE
            Node 4    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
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
