*** Settings ***
Resource    layer2.resource

*** Keywords ***
Node 3
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        ${flag}    Return Known False
        IF    $flag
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
        ${flag}    Return Known False
        IF    $flag
            Node 5    ${target}    left
        ELSE
            Node 5    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
