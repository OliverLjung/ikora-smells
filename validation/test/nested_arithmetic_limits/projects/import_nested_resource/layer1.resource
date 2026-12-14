*** Settings ***
Resource    layer2.resource

*** Keywords ***
Node 2
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 3    ${target}    right
        ELSE
            Node 3    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
