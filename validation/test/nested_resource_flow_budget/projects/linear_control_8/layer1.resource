*** Settings ***
Resource    layer2.resource

*** Keywords ***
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
