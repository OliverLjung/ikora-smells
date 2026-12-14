*** Settings ***

*** Keywords ***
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
Node 9
    [Arguments]    ${target}    ${label}
    Run Keyword    ${target}
