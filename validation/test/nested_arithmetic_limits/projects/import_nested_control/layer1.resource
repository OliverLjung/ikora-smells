*** Settings ***
Resource    layer2.resource

*** Keywords ***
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
