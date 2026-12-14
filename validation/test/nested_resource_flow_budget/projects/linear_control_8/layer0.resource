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
